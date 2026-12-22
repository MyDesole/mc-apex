import java.nio.file.*;
import java.util.zip.ZipFile;
import java.util.HashSet;
import java.util.Set;
import jdk.internal.org.objectweb.asm.*;

public final class PatchLifecycle implements Opcodes {
    public static void main(String[] args) throws Exception {
        String entry = "org/bukkit/plugin/SimplePluginManager.class";
        byte[] source;
        try (ZipFile jar = new ZipFile(args[0])) {
            source = jar.getInputStream(jar.getEntry(entry)).readAllBytes();
        }
        ClassReader reader = new ClassReader(source);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        Set<String> hooked = new HashSet<>();
        reader.accept(new ClassVisitor(ASM7, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc,
                    String signature, String[] exceptions) {
                MethodVisitor original = super.visitMethod(access, name, desc, signature, exceptions);
                boolean lifecycle = (name.equals("loadPlugin") && desc.equals("(Ljava/io/File;)Lorg/bukkit/plugin/Plugin;"))
                        || ((name.equals("enablePlugin") || name.equals("disablePlugin"))
                            && desc.equals("(Lorg/bukkit/plugin/Plugin;)V"))
                        || (name.equals("clearPlugins") && desc.equals("()V"));
                if (!lifecycle) return original;
                return new MethodVisitor(ASM7, original) {
                    @Override public void visitInsn(int opcode) {
                        if (opcode == RETURN || opcode == ARETURN) {
                            super.visitVarInsn(ALOAD, 0);
                            super.visitMethodInsn(INVOKESTATIC, "net/techcable/tacospigot/CompatHacks",
                                    "refreshProtocolSupport", "(Lorg/bukkit/plugin/PluginManager;)V", false);
                            hooked.add(name);
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        }, 0);
        if (!hooked.equals(Set.of("loadPlugin", "enablePlugin", "disablePlugin", "clearPlugins"))) {
            throw new IllegalStateException("Unexpected lifecycle hooks: " + hooked);
        }
        Path target = Path.of(args[1]).resolve(entry);
        Files.createDirectories(target.getParent());
        Files.write(target, writer.toByteArray());
    }
}
