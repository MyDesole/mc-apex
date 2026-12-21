import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;

public final class PatchSecurity implements Opcodes {
    static int opCalls, opGetter, updaterMethods, commandNames, namespaceCalls, integrationCalls;
    static String annotationText(String value) {
        if (value.startsWith("alleyitems")) return value.replaceFirst("alleyitems", "apexduels.items");
        if (value.startsWith("alley")) return value.replaceFirst("alley", "apexduels");
        return value.replace("Alley", "APEX Duels");
    }
    static void annotations(List<AnnotationNode> list, boolean main) {
        if (list == null) return;
        for (AnnotationNode a : list) {
            if (!a.desc.endsWith("/CommandData;") && !a.desc.endsWith("/CompleterData;")) continue;
            if (a.values == null) continue;
            for (int i=0; i<a.values.size(); i+=2) {
                String key=(String)a.values.get(i); Object value=a.values.get(i+1);
                if (key.equals("permission")) continue; // existing grants remain compatible
                if (key.equals("aliases") && value instanceof List) {
                    List<?> values=(List<?>)value;
                    List<String> aliases=new ArrayList<>();
                    for(Object v:values) {
                        String s=(String)v;
                        if (main) continue;
                        aliases.add(annotationText(s));
                    }
                    if (!aliases.equals(values)) { a.values.set(i+1, aliases); commandNames++; }
                } else if (value instanceof String) {
                    String updated=annotationText((String)value);
                    if (!updated.equals(value)) { a.values.set(i+1,updated); commandNames++; }
                }
            }
        }
    }
    static String visible(String s) {
        // Keep class/package names, permission nodes, storage keys and metadata identifiers.
        if (s.startsWith("dev.revere.") || s.startsWith("dev/revere/") || s.startsWith("alley.")
                || s.startsWith("Alley-") || s.equals("Alley") || s.contains("Ljava/")) return s;
        if (s.startsWith("http") || s.startsWith("https")) return s;
        return s.replace("Alley Practice", "APEX Duels").replace("Alley's", "APEX Duels")
                .replace("Alley", "APEX Duels").replace("discord.gg/alley-practice", "mc-apex.ru/support");
    }
    static byte[] patch(String path, byte[] bytes) {
        ClassNode c=new ClassNode(ASM8);
        new ClassReader(bytes).accept(c, 0);
        boolean npc=path.startsWith("me/messageofdeath/CommandNPC/");
        boolean framework=path.equals("dev/revere/alley/library/command/CommandFrameworkImpl.class");
        boolean updater=path.equals("dev/revere/alley/bootstrap/internal/UpdaterServiceImpl.class");
        boolean prefix=path.equals("dev/revere/alley/common/text/CC.class");
        boolean changed=false;
        for(MethodNode m:c.methods) {
            int annotationChanges = commandNames;
            annotations(m.visibleAnnotations, path.endsWith("/AlleyCommand.class"));
            if (annotationChanges != commandNames) changed=true;
            if (updater && Set.of("setup","initialize","checkForUpdates","downloadAndUpdate",
                    "getLatestVersion","shouldAutoUpdate").contains(m.name)) {
                m.instructions.clear(); m.tryCatchBlocks.clear();
                if(m.localVariables!=null)m.localVariables.clear();
                m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;
                switch(Type.getReturnType(m.desc).getSort()) {
                    case Type.VOID: m.instructions.add(new InsnNode(RETURN)); break;
                    case Type.BOOLEAN: m.instructions.add(new InsnNode(ICONST_0));m.instructions.add(new InsnNode(IRETURN));break;
                    default:m.instructions.add(new LdcInsnNode(""));m.instructions.add(new InsnNode(ARETURN));
                }
                m.maxStack=1; updaterMethods++; changed=true; continue;
            }
            if (npc && path.endsWith("/NPCCommand.class") && m.name.equals("asOp") && m.desc.equals("()Z")) {
                m.instructions.clear();m.tryCatchBlocks.clear();if(m.localVariables!=null)m.localVariables.clear();
                m.instructions.add(new InsnNode(ICONST_0));m.instructions.add(new InsnNode(IRETURN));m.maxStack=1;
                opGetter++; changed=true;continue;
            }
            for(AbstractInsnNode insn:m.instructions.toArray()) {
                if(insn instanceof MethodInsnNode) {
                    MethodInsnNode call=(MethodInsnNode)insn;
                    if(npc && call.owner.equals("org/bukkit/entity/Player") && call.name.equals("setOp") && call.desc.equals("(Z)V")) {
                        m.instructions.set(call,new InsnNode(POP2));opCalls++;changed=true;
                    } else if(framework && call.owner.endsWith("/PluginConstant") && call.name.equals("getName")) {
                        InsnList replace=new InsnList();replace.add(new InsnNode(POP));replace.add(new LdcInsnNode("apexduels"));
                        m.instructions.insertBefore(call,replace);m.instructions.remove(call);namespaceCalls++;changed=true;
                    } else if(prefix && call.owner.equals("org/bukkit/plugin/PluginDescriptionFile") && call.name.equals("getName")) {
                        InsnList replace=new InsnList();replace.add(new InsnNode(POP));replace.add(new LdcInsnNode("APEX Duels"));
                        m.instructions.insertBefore(call,replace);m.instructions.remove(call);changed=true;
                    }
                } else if(insn instanceof LdcInsnNode && ((LdcInsnNode)insn).cst instanceof String
                        && Set.of("alley:duel","alley:leave").contains(((LdcInsnNode)insn).cst)) {
                    LdcInsnNode ldc=(LdcInsnNode)insn;
                    ldc.cst=((String)ldc.cst).replace("alley:", "apexduels:");
                    integrationCalls++;changed=true;
                } else if(!npc && insn instanceof LdcInsnNode && ((LdcInsnNode)insn).cst instanceof String) {
                    LdcInsnNode ldc=(LdcInsnNode)insn;String old=(String)ldc.cst, value=visible(old);
                    if(!value.equals(old)){ldc.cst=value;changed=true;}
                }
            }
        }
        // Rebuild constants from live nodes so removed update URLs and command aliases do not survive.
        if (!changed) return bytes;
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(writer);
        return writer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        Path input=Path.of(args[0]), output=Path.of(args[1]);
        if(input.toRealPath().equals(output.toAbsolutePath())) throw new IllegalArgumentException("Never overwrite baseline");
        try(ZipFile zip=new ZipFile(input.toFile());ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(output))) {
            for(ZipEntry e:Collections.list(zip.entries())) {
                byte[] bytes=zip.getInputStream(e).readAllBytes();
                String name=e.getName();
                if(name.endsWith(".class") && (name.startsWith("dev/revere/alley/") || name.startsWith("me/messageofdeath/CommandNPC/") || name.startsWith("ru/mcapex/") || name.startsWith("local/"))) bytes=patch(name,bytes);
                out.putNextEntry(new ZipEntry(name));out.write(bytes);out.closeEntry();
            }
        }
        boolean npc=input.getFileName().toString().contains("CommandNPC");
        boolean integration=args.length>2 && args[2].equals("integration");
        if(npc && (opCalls!=3 || opGetter!=1))throw new IllegalStateException("Unexpected OP patch sites: "+opCalls+"/"+opGetter);
        if(!npc && !integration && (updaterMethods!=6 || namespaceCalls!=7))throw new IllegalStateException("Unexpected core patch sites: updater="+updaterMethods+" namespace="+namespaceCalls);
        if(integration && integrationCalls!=1) throw new IllegalStateException("Unexpected namespace compatibility sites: "+integrationCalls);
        System.out.println("patch OK op="+opCalls+" updater="+updaterMethods+" namespace="+namespaceCalls+" command names="+commandNames);
    }
}
