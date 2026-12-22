import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Fail closed against an unexpected baseline. Does not replace or suppress gameplay calls. */
public final class PatchDiagnostics {
    static final String HOOK="apex/diagnostics/CoreProbe",NMS="net/minecraft/server/v1_8_R3/";
    static final Map<String,String[]> SITES=new LinkedHashMap<>();
    static {
        SITES.put("EntityPlayer",new String[]{"player_invulnerable","spawn_invulnerable","pvp_or_team_rule","arrow_pvp_rule","delegated"});
        SITES.put("EntityHuman",new String[]{"human_invulnerable","abilities_invulnerable","dead","peaceful_scaled_damage","delegated"});
        SITES.put("EntityLiving",new String[]{"living_invulnerable","client_world","dead","fire_resistance","no_damage_window","damage_pipeline_rejected","damage_pipeline_rejected","accepted"});
    }
    public static void main(String[] args)throws Exception {
        Map<String,byte[]> changed=new LinkedHashMap<>();
        Map<String,Integer> counts=new LinkedHashMap<>();
        try(ZipFile zip=new ZipFile(args[0])){
            List<String> targets=new ArrayList<>(Arrays.asList(NMS+"PlayerConnection",NMS+"MinecraftServer",NMS+"ApexAttackReach","org/bukkit/plugin/RegisteredListener"));
            for(String entity:SITES.keySet())targets.add(NMS+entity);
            for(String name:targets){
                ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
                new ClassReader(zip.getInputStream(zip.getEntry(name+".class")).readAllBytes()).accept(new ClassVisitor(Opcodes.ASM9,writer){
                    public MethodVisitor visitMethod(int access,String method,String desc,String sig,String[] ex){
                        MethodVisitor base=super.visitMethod(access,method,desc,sig,ex);
                        boolean route=name.endsWith("/PlayerConnection")&&method.equals("a")&&desc.equals("(L"+NMS+"PacketPlayInUseEntity;)V");
                        boolean tick=name.endsWith("/MinecraftServer")&&method.equals("A")&&desc.equals("(Ljava/util/function/BooleanSupplier;)V");
                        boolean handler=name.equals("org/bukkit/plugin/RegisteredListener")&&method.equals("callEvent");
                        String entity=name.substring(name.lastIndexOf('/')+1);
                        boolean box=name.endsWith("/ApexAttackReach")&&method.equals("compensatedBox")&&desc.equals("(L"+NMS+"EntityPlayer;L"+NMS+"EntityPlayer;)L"+NMS+"AxisAlignedBB;");
                        boolean damage=SITES.containsKey(entity)&&method.equals("damageEntity")&&desc.equals("(L"+NMS+"DamageSource;F)Z");
                        if(!(route||tick||handler||damage||box))return base;
                        return new MethodVisitor(Opcodes.ASM9,base){
                            int returns;
                            void count(String key){counts.put(key,counts.getOrDefault(key,0)+1);}
                            public void visitCode(){
                                super.visitCode();
                                if(box)count("box");
                                if(tick){super.visitMethodInsn(184,HOOK,"tickStart","()V",false);count("tick");}
                                if(handler){super.visitVarInsn(25,0);super.visitVarInsn(25,1);super.visitInsn(4);super.visitMethodInsn(184,HOOK,"handler","(Lorg/bukkit/plugin/RegisteredListener;Lorg/bukkit/event/Event;Z)V",false);count("handler");}
                            }
                            public void visitMethodInsn(int op,String owner,String called,String descriptor,boolean itf){
                                if(owner.equals(HOOK))throw new IllegalStateException("Already instrumented");
                                if(route&&owner.equals(NMS+"ApexAttackReach")&&called.equals("distanceSquared")){
                                    super.visitMethodInsn(184,HOOK,"reach",descriptor,false);count("reach");return;
                                }
                                if(route&&owner.equals(NMS+"EntityPlayer")&&called.equals("attack")){
                                    super.visitMethodInsn(184,HOOK,"attack","(L"+NMS+"EntityPlayer;L"+NMS+"Entity;)V",false);count("attack");return;
                                }
                                super.visitMethodInsn(op,owner,called,descriptor,itf);
                                if(route&&owner.equals(NMS+"PlayerConnectionUtils")&&called.equals("ensureMainThread")){
                                    super.visitVarInsn(25,0);super.visitFieldInsn(180,NMS+"PlayerConnection","player","L"+NMS+"EntityPlayer;");
                                    super.visitVarInsn(25,1);super.visitMethodInsn(184,HOOK,"begin","(L"+NMS+"EntityPlayer;L"+NMS+"PacketPlayInUseEntity;)V",false);count("begin");
                                }
                            }
                            public void visitInsn(int op){
                                if(op==177){
                                    if(route)super.visitMethodInsn(184,HOOK,"end","()V",false);
                                    if(tick)super.visitMethodInsn(184,HOOK,"tickEnd","()V",false);
                                    if(handler){super.visitVarInsn(25,0);super.visitVarInsn(25,1);super.visitInsn(3);super.visitMethodInsn(184,HOOK,"handler","(Lorg/bukkit/plugin/RegisteredListener;Lorg/bukkit/event/Event;Z)V",false);}
                                }
                                if(box&&op==176){
                                    super.visitInsn(89);super.visitVarInsn(25,0);super.visitVarInsn(25,1);
                                    super.visitMethodInsn(184,HOOK,"compensated","(L"+NMS+"AxisAlignedBB;L"+NMS+"EntityPlayer;L"+NMS+"EntityPlayer;)V",false);
                                }
                                if(damage&&op==172){
                                    String[] sites=SITES.get(entity);
                                    if(returns>=sites.length)throw new IllegalStateException("Unexpected return in "+entity);
                                    super.visitInsn(89);super.visitVarInsn(25,0);super.visitVarInsn(25,1);super.visitVarInsn(23,2);
                                    super.visitLdcInsn(entity+":"+sites[returns++]);
                                    super.visitMethodInsn(184,HOOK,"damage","(ZL"+NMS+"EntityLiving;L"+NMS+"DamageSource;FLjava/lang/String;)V",false);
                                }
                                super.visitInsn(op);
                            }
                            public void visitEnd(){
                                if(damage&&returns!=SITES.get(entity).length)throw new IllegalStateException("Wrong number of damage returns: "+entity+" "+returns);
                                super.visitEnd();
                            }
                        };
                    }
                },0);
                changed.put(name+".class",writer.toByteArray());
            }
            for(String key:Arrays.asList("tick","handler","reach","attack","begin","box"))
                if(counts.getOrDefault(key,0)!=1)throw new IllegalStateException("Wrong hook count "+key+counts);
            try(ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(Path.of(args[1])))){
                Enumeration<? extends ZipEntry> entries=zip.entries();
                while(entries.hasMoreElements()){
                    ZipEntry e=entries.nextElement();out.putNextEntry(new ZipEntry(e.getName()));
                    out.write(changed.containsKey(e.getName())?changed.get(e.getName()):zip.getInputStream(e).readAllBytes());out.closeEntry();
                }
                try(var paths=Files.walk(Path.of(args[2]))){
                    for(Path p:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class"))::iterator){
                        out.putNextEntry(new ZipEntry(Path.of(args[2]).relativize(p).toString().replace('\\','/')));
                        out.write(Files.readAllBytes(p));out.closeEntry();
                    }
                }
            }
        }
        System.out.println("Transparent hooks: "+counts+"; existing classes modified: "+changed.size());
    }
}
