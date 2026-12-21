import com.sun.tools.attach.VirtualMachine;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

public final class ActivateLoginGuard {
    private static final String PLAYER_LIST = "net.minecraft.server.v1_8_R3.PlayerList";

    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1], args[2]);
        } finally {
            vm.detach();
        }
    }

    public static void agentmain(String jarPath, Instrumentation instrumentation) throws Exception {
        try (ZipFile jar = new ZipFile(Path.of(jarPath).toFile());
             var entry = jar.getInputStream(jar.getEntry(PLAYER_LIST.replace('.', '/') + ".class"))) {
            instrumentation.redefineClasses(new ClassDefinition(Class.forName(PLAYER_LIST), entry.readAllBytes()));
        }
    }
}
