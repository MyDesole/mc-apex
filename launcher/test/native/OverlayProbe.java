import java.io.File;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;

public class OverlayProbe {
    static Method method(Class<?> type, String a, String b, Class<?>... args) throws Exception {
        try { return type.getMethod(a, args); } catch (NoSuchMethodException e) { return type.getMethod(b, args); }
    }
    static Object field(Object obj, String a, String b) throws Exception {
        Field f; try { f = obj.getClass().getDeclaredField(a); } catch (NoSuchFieldException e) { f = obj.getClass().getDeclaredField(b); }
        f.setAccessible(true); return f.get(obj);
    }
    public static void premain(String args, Instrumentation instrumentation) {
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(5000);
                ClassLoader loader = (ClassLoader) Class.forName("net.minecraft.launchwrapper.Launch").getField("classLoader").get(null);
                Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft", false, loader);
                Object mc = method(minecraft, "getMinecraft", "func_71410_x").invoke(null);
                Method schedule = method(minecraft, "addScheduledTask", "func_152344_a", Runnable.class);
                Class<?> gui = Class.forName("net.minecraft.client.gui.GuiScreen", false, loader);
                for (int i = 0; i < 30; i++) {
                    Object current = field(mc, "currentScreen", "field_71462_r");
                    if (current != null && current.getClass().getName().endsWith("GuiMainMenu")) break;
                    Thread.sleep(1000);
                }
                Class<?> social = Class.forName("ru.mcapex.mod.forge.ApexSocialScreen", false, loader);
                Constructor<?> constructor = social.getDeclaredConstructor(gui); constructor.setAccessible(true);
                Object screen = constructor.newInstance(new Object[]{null});
                schedule.invoke(mc, (Runnable) () -> {
                    try { method(minecraft, "displayGuiScreen", "func_147108_a", gui).invoke(mc, screen); }
                    catch (Exception e) { throw new RuntimeException(e); }
                });
                Thread.sleep(3500);
                Object rows = field(screen, "rows", "rows");
                if (((Number) rows.getClass().getMethod("size").invoke(rows)).intValue() != 2) throw new Exception("Friends did not load from bridge");
                schedule.invoke(mc, (Runnable) () -> {
                    try {
                        Method click = social.getDeclaredMethod("func_73864_a", int.class, int.class, int.class); click.setAccessible(true);
                        click.invoke(screen, ((Number) field(screen, "x", "x")).intValue() + 20, ((Number) field(screen, "y", "y")).intValue() + 65, 0);
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                Thread.sleep(2500);
                Object history = field(screen, "messages", "messages");
                if (((Number) history.getClass().getMethod("size").invoke(history)).intValue() != 1) throw new Exception("Conversation did not load");
                schedule.invoke(mc, (Runnable) () -> {
                    try {
                        Class<?> helper = Class.forName("net.minecraft.util.ScreenShotHelper", false, loader);
                        Object framebuffer = method(minecraft, "getFramebuffer", "func_147110_a").invoke(mc);
                        for (Method m : helper.getMethods()) {
                            if (m.getParameterTypes().length == 5 && m.getParameterTypes()[0] == File.class) {
                                m.invoke(null, new File(args), "apex-overlay.png", field(mc, "displayWidth", "field_71443_c"), field(mc, "displayHeight", "field_71440_d"), framebuffer); break;
                            }
                        }
                        System.out.println("APEX_NATIVE_OVERLAY_PASS friends and conversation rendered, game thread responsive");
                        method(minecraft, "shutdown", "func_71400_g").invoke(mc);
                    } catch (Exception e) { e.printStackTrace(); System.exit(2); }
                });
            } catch (Exception e) { e.printStackTrace(); System.exit(2); }
        }, "apex-overlay-probe"); thread.setDaemon(true); thread.start();
    }
}
