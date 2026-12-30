package kr.ishs.raibit.ishsMinecraftRpg.manage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 서버를 켠 채로 고칠 수 있는 설정 파일. 여기 적힌 자리의 .yml 만 읽고 쓰며, 쓰기 전의 파일은 항상 백업한다.
 */
public final class ConfigFiles {

    /** 파일을 고친 뒤 무엇으로 적용하는지 */
    public enum Reload { PLUGIN, BETONQUEST, MYTHICMOBS, PAPER }

    private record Place(Pattern path, Reload reload) {}

    static final String OWN = "plugins/ishsMinecraftRpg/";
    private static final List<Place> PLACES = List.of(
            new Place(Pattern.compile("plugins/ishsMinecraftRpg/(?!club-scores\\.yml$)[^/]+\\.yml"), Reload.PLUGIN),
            new Place(Pattern.compile("plugins/BetonQuest/(config|lang/ko-KR|QuestPackages/.+)\\.yml"), Reload.BETONQUEST),
            new Place(Pattern.compile("plugins/MythicMobs/Mobs/[^/]+\\.yml"), Reload.MYTHICMOBS),
            new Place(Pattern.compile("config/paper-(global|world-defaults)\\.yml"), Reload.PAPER));
    private static final List<String> ROOTS =
            List.of("plugins/ishsMinecraftRpg", "plugins/BetonQuest", "plugins/MythicMobs/Mobs", "config");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final int KEEP_BACKUPS = 300;
    static final int MAX_BYTES = 2 * 1024 * 1024;

    private final Path server;
    private final Path backups;

    public ConfigFiles(Path server, Path backups) {
        this.server = server.toAbsolutePath().normalize();
        this.backups = backups.toAbsolutePath().normalize();
    }

    /** "plans.yml" 처럼 이름만 적으면 이 플러그인의 파일로 본다 */
    public static String fullName(String name) {
        String path = name.replace('\\', '/');
        return path.contains("/") ? path : OWN + path;
    }

    public static Reload reloadFor(String name) {
        String path = fullName(name);
        if (!List.of(path.split("/")).contains("..")) {
            for (Place place : PLACES) if (place.path().matcher(path).matches()) return place.reload();
        }
        throw new IllegalArgumentException("고칠 수 없는 파일입니다: " + name);
    }

    public List<String> list() throws IOException {
        List<String> names = new ArrayList<>();
        for (String root : ROOTS) {
            Path dir = server.resolve(root);
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(Files::isRegularFile).map(p -> server.relativize(p).toString().replace('\\', '/'))
                        .filter(p -> PLACES.stream().anyMatch(place -> place.path().matcher(p).matches()))
                        .sorted().forEach(names::add);
            }
        }
        return names;
    }

    public String read(String name) throws IOException {
        return decode(Files.readAllBytes(existing(name)));
    }

    public boolean exists(String name) throws IOException {
        reloadFor(name);
        return Files.isRegularFile(server.resolve(fullName(name)));
    }

    /**
     * 형식을 확인하고, 지금 파일을 백업한 뒤 바꾼다. 형식이 틀리면 아무것도 바꾸지 않는다.
     * 대화와 몬스터는 없는 파일이면 새로 만든다.
     */
    public void write(String name, String text) throws IOException {
        // 브라우저는 줄바꿈을 \n 으로 보낸다. 원래 파일이 윈도우 줄바꿈이면 그대로 맞춘다
        if (exists(name) && !text.contains("\r\n") && read(name).contains("\r\n")) text = text.replace("\n", "\r\n");
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("파일이 너무 큽니다.");
        if (!(YamlEdit.parse(text) instanceof java.util.Map)) throw new IllegalArgumentException("비어 있거나 설정 파일 모양이 아닙니다.");
        Reload kind = reloadFor(name);
        if (!exists(name) && (kind == Reload.BETONQUEST || kind == Reload.MYTHICMOBS)) {
            Path file = server.resolve(fullName(name)).normalize();
            if (!Files.isDirectory(file.getParent()) || !file.getParent().toRealPath().startsWith(server.toRealPath())) {
                throw new IllegalArgumentException("폴더가 없습니다: " + fullName(name));
            }
            replace(file, bytes);
            return;
        }
        Path file = existing(name);
        backup(name, file);
        replace(file, bytes);
    }

    /** 방금 {@link #write} 한 것을 없던 일로 한다. 적용하지 못한 파일은 백업에도 남기지 않는다 */
    public void cancel(String name, boolean created) throws IOException {
        Path file = existing(name);
        if (created) {
            Files.delete(file);
            return;
        }
        Path last = backupsOf(name).getLast();
        replace(file, Files.readAllBytes(last));
        Files.delete(last);
    }

    /** 가장 최근 백업으로 되돌린다. 되돌리기 전 파일도 백업하므로 한 번 더 부르면 다시 원래대로 돌아간다 */
    public String undo(String name) throws IOException {
        Path file = existing(name);
        List<Path> kept = backupsOf(name);
        if (kept.isEmpty()) throw new IllegalArgumentException("되돌릴 백업이 없습니다: " + fullName(name));
        Path last = kept.getLast();
        byte[] old = Files.readAllBytes(last);
        backup(name, file);
        replace(file, old);
        Files.deleteIfExists(last);
        return last.getFileName().toString().substring(0, 19);
    }

    /** 이 플러그인의 설정 파일 가운데 형식이 잘못된 것. 이름과 이유 */
    public TreeMap<String, String> broken() throws IOException {
        TreeMap<String, String> found = new TreeMap<>();
        for (String name : list()) {
            if (!name.startsWith(OWN)) continue;
            try {
                YamlEdit.parse(read(name));
            } catch (IllegalArgumentException e) {
                found.put(name.substring(OWN.length()), e.getMessage());
            }
        }
        return found;
    }

    private Path existing(String name) throws IOException {
        reloadFor(name);
        Path file = server.resolve(fullName(name)).normalize();
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("파일이 없습니다: " + fullName(name));
        // 링크를 따라 서버 폴더 밖의 파일을 건드리지 않는다
        if (!file.toRealPath().startsWith(server.toRealPath())) throw new IllegalArgumentException("고칠 수 없는 파일입니다: " + name);
        return file;
    }

    private static String flat(String name) {
        return fullName(name).replace('/', '~');
    }

    private List<Path> backupsOf(String name) throws IOException {
        if (!Files.isDirectory(backups)) return List.of();
        String end = "__" + flat(name);
        try (Stream<Path> all = Files.list(backups)) {
            return all.filter(p -> p.getFileName().toString().endsWith(end)).sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        }
    }

    private void backup(String name, Path file) throws IOException {
        Files.createDirectories(backups);
        LocalDateTime now = LocalDateTime.now();
        Path target;
        do {
            target = backups.resolve(STAMP.format(now) + "__" + flat(name));
            now = now.plusNanos(1_000_000);
        } while (Files.exists(target));
        Files.copy(file, target);
        try (Stream<Path> all = Files.list(backups)) {
            List<Path> old = all.filter(p -> p.getFileName().toString().contains("__"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            for (int i = 0; i < old.size() - KEEP_BACKUPS; i++) Files.deleteIfExists(old.get(i));
        }
    }

    private static void replace(Path file, byte[] bytes) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** 메모장이 ANSI 로 저장한 파일은 한글이 깨진 채 읽히므로 거절한다 */
    static String decode(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("UTF-8 로 저장된 파일이 아닙니다.");
        }
    }
}
