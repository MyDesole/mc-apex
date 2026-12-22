package ru.mcapex.mod.forge;
import net.minecraft.client.Minecraft;
import net.minecraft.command.*;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.*;
import net.minecraftforge.client.ClientCommandHandler;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.datatransfer.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class ClientHooks {
    private static final Map<String,Path> SHOTS=new LinkedHashMap<String,Path>();
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"apex-screenshots");t.setDaemon(true);return t;});
    public static boolean hideArmor(net.minecraft.entity.EntityLivingBase entity){return ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("visualNoise")&&ApexHud.instance.preferences.flag("hideOwnArmor")&&entity==Minecraft.getMinecraft().thePlayer;}
    public static void fireTransform(){net.minecraft.client.renderer.GlStateManager.pushMatrix();if(ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("visualNoise"))net.minecraft.client.renderer.GlStateManager.translate(0,-(1-ApexHud.instance.preferences.option("fireHeight")/100)*.8,0);}
    public static boolean disableHurtCamera(){return ApexHud.instance!=null&&ApexHud.instance.preferences.enabled("noHurtCam");}
    public static IChatComponent screenshot(IChatComponent original,File gameDirectory){
        if(ApexHud.instance==null||!ApexHud.instance.preferences.enabled("screenshots"))return original;
        try{
            Path root=new File(gameDirectory,"screenshots").toPath().toRealPath();Path found=findFile(original,root);if(found==null)return original;
            String token=UUID.randomUUID().toString();synchronized(SHOTS){SHOTS.put(token,found);while(SHOTS.size()>1000)SHOTS.remove(SHOTS.keySet().iterator().next());}
            IChatComponent line=new ChatComponentText(ApexI18n.tr("§dAPEX §8· §fСкриншот сохранён: §7")+found.getFileName()+"\n");
            add(line,ApexI18n.tr("Скопировать"),token,"copy");add(line,ApexI18n.tr("В папку"),token,"folder");add(line,ApexI18n.tr("Удалить"),token,"delete");return line;
        }catch(Exception e){return original;}
    }
    private static Path findFile(IChatComponent component,Path root){
        ClickEvent click=component.getChatStyle().getChatClickEvent();
        if(click!=null&&click.getAction()==ClickEvent.Action.OPEN_FILE)try{Path p=Paths.get(click.getValue()).toRealPath();if(p.getParent().equals(root)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")&&Files.isRegularFile(p))return p;}catch(IOException ignored){}
        if(component instanceof ChatComponentTranslation)for(Object arg:((ChatComponentTranslation)component).getFormatArgs())if(arg instanceof IChatComponent){Path p=findFile((IChatComponent)arg,root);if(p!=null)return p;}
        for(IChatComponent child:component.getSiblings()){Path p=findFile(child,root);if(p!=null)return p;}return null;
    }
    private static void add(IChatComponent root,String label,String token,String action){ChatComponentText link=new ChatComponentText("§d["+label+"] ");link.getChatStyle().setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/apexshot "+action+" "+token));root.appendSibling(link);}
    static void register(){ClientCommandHandler.instance.registerCommand(new CommandBase(){
        public String getCommandName(){return "apexshot";}public String getCommandUsage(ICommandSender sender){return "/apexshot <copy|folder|delete> <id>";}public int getRequiredPermissionLevel(){return 0;}
        public void processCommand(ICommandSender sender,String[] args){
            if(args.length!=2||!Arrays.asList("copy","folder","delete").contains(args[0]))return;
            Path path;synchronized(SHOTS){path=SHOTS.get(args[1]);}if(path==null){say(ApexI18n.tr("Действие недоступно: скриншот из другой сессии."));return;}
            final Path file=path;final String token=args[1],action=args[0];
            IO.execute(()->{try{
                Path root=new File(Minecraft.getMinecraft().mcDataDir,"screenshots").toPath().toRealPath();if(!file.toRealPath().getParent().equals(root)||!file.getFileName().toString().endsWith(".png"))throw new IOException(ApexI18n.tr("Недопустимый путь"));
                if(action.equals("copy")){final Image image=ImageIO.read(file.toFile());if(image==null)throw new IOException(ApexI18n.tr("Не удалось прочитать изображение"));Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable(){public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{DataFlavor.imageFlavor};}public boolean isDataFlavorSupported(DataFlavor flavor){return DataFlavor.imageFlavor.equals(flavor);}public Object getTransferData(DataFlavor flavor)throws UnsupportedFlavorException{if(!isDataFlavorSupported(flavor))throw new UnsupportedFlavorException(flavor);return image;}},null);say(ApexI18n.tr("Изображение скопировано в буфер обмена."));}
                else if(action.equals("folder")){if(!Desktop.isDesktopSupported())throw new IOException(ApexI18n.tr("Открытие папки недоступно"));Desktop.getDesktop().open(root.toFile());}
                else {Files.delete(file);synchronized(SHOTS){SHOTS.remove(token);}say(ApexI18n.tr("Скриншот удалён."));}
            }catch(Exception e){say(ApexI18n.tr("Не удалось выполнить действие: ")+(e.getMessage()==null?ApexI18n.tr("буфер обмена недоступен"):e.getMessage()));}});
        }
    });}
    static void say(String text){Minecraft.getMinecraft().addScheduledTask(()->{if(Minecraft.getMinecraft().thePlayer!=null)Minecraft.getMinecraft().thePlayer.addChatMessage(new ChatComponentText("§dAPEX §8· §7"+text));});}
}
