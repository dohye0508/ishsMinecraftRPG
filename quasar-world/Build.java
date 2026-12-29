import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.stream.*;
import javax.tools.*;

/** Run in quasar-world with JDK 25. Neither server files nor user data are edited. */
public final class Build {
    static List<Path> files(Path dir, String ext) throws IOException {
        try (var stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(ext)).sorted().toList();
        }
    }

    static void compile(Path in, Path out, List<Path> deps) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK 25 required");
        try (var fm = compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8)) {
            fm.setLocationFromPaths(StandardLocation.CLASS_PATH, deps);
            fm.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(Files.createDirectories(out)));
            var opts = List.of("--release", "25", "-encoding", "UTF-8", "-proc:none");
            if (!compiler.getTask(null, fm, null, opts, null, fm.getJavaFileObjectsFromPaths(files(in, ".java"))).call())
                throw new IllegalStateException("Compilation failed for " + in);
        }
    }

    static void add(JarOutputStream out, Path file, String name) throws IOException {
        var entry = new JarEntry(name);
        entry.setTimeLocal(java.time.LocalDateTime.of(2026, 12, 28, 0, 0));
        out.putNextEntry(entry);
        Files.copy(file, out);
        out.closeEntry();
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2)
            throw new IllegalArgumentException("Usage: java Build.java <Paper-server-directory> [patched-RPG.jar]");
        Path server = Path.of(args[0]).toAbsolutePath().normalize();
        Path plugins = server.resolve("plugins");
        Path rpg = args.length == 2 ? Path.of(args[1]) : plugins.resolve("ishsMinecraftRpg-1.0-SNAPSHOT.jar");
        List<Path> jars = files(server.resolve("libraries"), ".jar");
        List<Path> deps = new ArrayList<>();
        for (var f : jars) if (!f.getFileName().toString().matches("adventure-.*-4\\..*")) deps.add(f);
        if (deps.stream().noneMatch(f -> f.getFileName().toString().startsWith("paper-api-26.2.")))
            throw new IllegalArgumentException("Start Paper 26.2 once to install the matching libraries");
        try (var stream = Files.list(plugins)) {
            var citizens = stream.filter(Files::isRegularFile).filter(f ->
                f.getFileName().toString().matches("(?i)Citizens(?:-.*)?\\.jar")).toList();
            if (citizens.size() != 1) throw new IllegalArgumentException("Expected one Citizens JAR in " + plugins);
            deps.add(citizens.getFirst());
        }
        try (var archive = new JarFile(rpg.toFile())) {
            var quests = archive.getEntry("kr/ishs/raibit/ishsMinecraftRpg/festival/SchoolQuests.class");
            if (quests == null || !new String(archive.getInputStream(quests).readAllBytes(),
                    StandardCharsets.ISO_8859_1).contains("quasarExchange"))
                throw new IllegalArgumentException("Build the RPG JAR from this repository first");
        }
        deps.add(rpg);
        Path build = Files.createDirectories(Path.of("build"));
        Path work = Files.createTempDirectory(build, "compile-");
        Path classes = work.resolve("classes"), tests = work.resolve("tests");
        compile(Path.of("src"), classes, deps);
        deps.add(classes);
        compile(Path.of("tools"), tests, deps);
        try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL(), tests.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            for (var test : List.of("GravityTest", "LensTest", "TesseractTest", "RainTest", "LabTest")) {
                try {
                    loader.loadClass("quasar." + test).getMethod("main", String[].class).invoke(null, (Object)new String[0]);
                } catch (InvocationTargetException e) {
                    throw new AssertionError(test, e.getCause());
                }
            }
        }
        var temp = work.resolve("QuasarWorld.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(temp))) {
            add(jar, Path.of("plugin.yml"), "plugin.yml");
            for (var file : files(classes, ".class"))
                add(jar, file, classes.relativize(file).toString().replace(File.separatorChar, '/'));
        }
        var output = build.resolve("QuasarWorld.jar");
        Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("QUASAR OK: " + output.toAbsolutePath());
    }
}
