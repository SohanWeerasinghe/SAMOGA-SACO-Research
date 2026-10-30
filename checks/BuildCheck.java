import javax.tools.ToolProvider;
import java.nio.file.*;
import java.util.*;
public class BuildCheck {
    public static void main(String[] args) throws Exception {
        List<String> jars = new ArrayList<>();
        for (String part : args[1].split(java.io.File.pathSeparator)) {
            if (part.endsWith("*")) {
                try (var entries = Files.list(Path.of(part.substring(0, part.length()-1)))) {
                    entries.filter(p -> p.toString().endsWith(".jar")).sorted().forEach(p -> jars.add(p.toString()));
                }
            } else jars.add(part);
        }
        List<String> options = new ArrayList<>(List.of("--release", "17", "-proc:none", "-cp",
                String.join(java.io.File.pathSeparator, jars), "-d", args[2]));
        Files.createDirectories(Path.of(args[2]));
        try (var files = Files.walk(Path.of(args[0]))) {
            files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> options.add(p.toString()));
        }
        for (int i=3; i<args.length; i++) options.add(args[i]);
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null, options.toArray(new String[0]));
        if (result != 0) throw new IllegalStateException("Compilation failed: " + result);
    }
}
