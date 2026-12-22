import com.sun.tools.attach.VirtualMachine;
import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

public final class ActivateIdleTicks {
    private static final String NMS="net.minecraft.server.v1_8_R3.";

    public static void main(String[] args) throws Exception {
        VirtualMachine vm=VirtualMachine.attach(args[0]);
        try { vm.loadAgent(args[1],args[2]); }
        finally { vm.detach(); }
    }

    public static void agentmain(String directory,Instrumentation instrumentation) throws Exception {
        Path base=Path.of(directory);
        ClassDefinition[] changes=new ClassDefinition[2];
        try (ZipFile jar=new ZipFile(base.resolve("candidate.jar").toFile())) {
            int index=0;
            for (String name:new String[]{"WorldServer","EntityArmorStand"}) {
                Class<?> type=Class.forName(NMS+name);
                String entry=type.getName().replace('.','/')+".class";
                try (InputStream input=jar.getInputStream(jar.getEntry(entry))) {
                    changes[index++]=new ClassDefinition(type,input.readAllBytes());
                }
            }
        }
        instrumentation.redefineClasses(changes);
        Files.writeString(base.resolve("result/status"),"active\n");
    }
}
