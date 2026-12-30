import com.sun.tools.attach.VirtualMachine;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * 켜져 있는 서버의 플러그인 코드를 새 jar 의 코드로 바꾼다. 쓰는 법은 README.md.
 *
 * 자바가 허용하는 것은 메서드 안의 내용을 바꾸는 것뿐이다. 클래스, 메서드, 필드가 늘거나 줄면 아무것도 바꾸지 않고 알려 준다.
 * 새 jar 는 plugins/update 에도 넣어 두어, 다음에 서버를 켤 때 그대로 이어진다.
 */
public class LivePatch {
    private static final String PACKAGE = "kr/ishs/raibit/ishsMinecraftRpg/";
    private static final String MAIN = "kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg";
    private static final String ANSWER = "ishsrpg.live-patch";

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || !List.of("check", "apply").contains(args[0])) {
            System.err.println("java LivePatch <check|apply> <서버 폴더> <새 jar> [서버 PID]");
            System.exit(2);
        }
        Path run = Path.of(args[1]).toRealPath();
        Path next = Path.of(args[2]).toRealPath();
        List<Path> installed;
        try (var all = Files.list(run.resolve("plugins"))) {
            installed = all.filter(p -> p.getFileName().toString().startsWith("ishsMinecraftRpg") && p.toString().endsWith(".jar")).toList();
        }
        if (installed.size() != 1) throw new IOException("plugins 안의 ishsMinecraftRpg jar 가 하나가 아닙니다: " + installed);

        String pid = args.length > 3 ? args[3] : find();
        // 서버는 다른 계정으로 돌 수 있어, 읽을 파일을 서버 폴더 안에 둔다
        Path work = Files.createDirectories(run.resolve("live-patch"));
        clean(work); // 지난번에 서버가 쥐고 있어 못 지운 것
        Path agent = Files.createFile(work.resolve("agent-" + System.nanoTime() + ".jar"));
        Path copy = work.resolve("next-" + System.nanoTime() + ".jar");
        String answer;
        try {
            writeAgent(agent);
            Files.copy(next, copy);
            VirtualMachine vm = VirtualMachine.attach(pid);
            try {
                vm.loadAgent(agent.toString(), args[0] + "|" + copy);
                answer = vm.getSystemProperties().getProperty(ANSWER);
            } finally {
                vm.detach();
            }
        } finally {
            clean(work);
        }
        System.out.println(answer);
        if (answer == null || !answer.startsWith("OK")) System.exit(1);
        if (args[0].equals("apply")) {
            Path update = Files.createDirectories(run.resolve("plugins/update")).resolve(installed.getFirst().getFileName());
            Files.copy(next, update, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("다음에 켤 때도 이어지도록 넣었습니다: " + update);
        }
    }

    private static void clean(Path work) throws IOException {
        try (var files = Files.list(work)) {
            for (Path file : files.toList()) {
                try {
                    Files.delete(file);
                } catch (IOException e) {
                    // 윈도우에서는 서버가 쥐고 있는 agent 를 서버가 꺼질 때까지 지울 수 없다
                }
            }
        }
    }

    private static String find() {
        List<String> found = new ArrayList<>();
        for (var vm : VirtualMachine.list()) if (vm.displayName().contains("paper")) found.add(vm.id());
        if (found.size() != 1) throw new IllegalArgumentException("서버를 하나로 정하지 못했습니다 " + found + ". 마지막에 PID 를 적어 주세요.");
        return found.getFirst();
    }

    private static void writeAgent(Path jar) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Agent-Class", "LivePatch");
        manifest.getMainAttributes().putValue("Can-Redefine-Classes", "true");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest);
             InputStream self = LivePatch.class.getResourceAsStream("LivePatch.class")) {
            if (self == null) throw new IOException("javac 로 먼저 컴파일해 주세요. (README.md)");
            out.putNextEntry(new JarEntry("LivePatch.class"));
            self.transferTo(out);
        }
    }

    // ---------------------------------------------------------------- 서버 안에서 도는 부분

    public static void agentmain(String args, Instrumentation inst) {
        String answer;
        try {
            int bar = args.indexOf('|');
            answer = patch(args.substring(0, bar).equals("apply"), Path.of(args.substring(bar + 1)), inst);
        } catch (Throwable t) {
            answer = "바꾸지 못했습니다. 서버는 그대로입니다: " + t;
        }
        System.setProperty(ANSWER, answer);
    }

    private static String patch(boolean apply, Path jar, Instrumentation inst) throws Exception {
        ClassLoader loader = null;
        for (Class<?> c : inst.getAllLoadedClasses()) if (c.getName().equals(MAIN)) loader = c.getClassLoader();
        if (loader == null) return "플러그인이 켜져 있지 않습니다.";
        Map<String, Class<?>> loaded = new HashMap<>();
        for (Class<?> c : inst.getAllLoadedClasses()) {
            if (c.getClassLoader() == loader && !c.isHidden()) loaded.put(c.getName().replace('.', '/'), c);
        }

        String memory = "ishsrpg.live-patch.sums"; // 앞서 바꾼 적이 있으면 디스크의 jar 와 메모리의 코드가 다르다
        @SuppressWarnings("unchecked")
        Map<String, byte[]> patched = (Map<String, byte[]>) System.getProperties().computeIfAbsent(memory, k -> new HashMap<String, byte[]>());

        List<ClassDefinition> changes = new ArrayList<>();
        List<String> restart = new ArrayList<>();
        TreeSet<String> names = new TreeSet<>();
        Map<String, byte[]> sums = new HashMap<>();
        try (JarFile next = new JarFile(jar.toFile())) {
            for (JarEntry entry : (Iterable<JarEntry>) next.stream()::iterator) {
                String path = entry.getName();
                if (!path.startsWith(PACKAGE) || !path.endsWith(".class")) continue;
                byte[] code;
                try (InputStream in = next.getInputStream(entry)) {
                    code = in.readAllBytes();
                }
                String name = path.substring(0, path.length() - 6);
                byte[] now = patched.get(name);
                if (now == null) {
                    try (InputStream in = loader.getResourceAsStream(path)) {
                        now = in == null ? null : in.readAllBytes();
                    }
                }
                if (Arrays.equals(now, code)) continue;
                String shown = name.substring(PACKAGE.length());
                Class<?> live = loaded.get(name);
                if (now == null) {
                    restart.add(shown + " (새 클래스)");
                    continue;
                }
                if (live == null) live = Class.forName(name.replace('/', '.'), false, loader); // 아직 쓰이지 않은 클래스
                changes.add(new ClassDefinition(live, code));
                sums.put(name, code);
                names.add(shown);
            }
        }
        if (!restart.isEmpty()) return "서버를 껐다 켜야 합니다. 켜진 채로 넣을 수 없는 것: " + String.join(", ", restart);
        if (changes.isEmpty()) return "OK 바뀐 코드가 없습니다.";
        if (!apply) return "OK 바뀔 클래스 " + changes.size() + "개: " + String.join(", ", names) + " (메서드나 필드가 늘었는지는 apply 때 확인합니다)";
        try {
            inst.redefineClasses(changes.toArray(new ClassDefinition[0])); // 모두 바뀌거나 하나도 바뀌지 않는다
        } catch (UnsupportedOperationException e) {
            return "서버를 껐다 켜야 합니다. 메서드나 필드가 늘거나 줄었습니다. 서버는 그대로입니다: " + e.getMessage();
        }
        patched.putAll(sums);
        return "OK 바꾼 클래스 " + changes.size() + "개: " + String.join(", ", names);
    }
}
