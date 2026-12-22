package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;
import java.io.IOException;
import java.util.*;

final class ApexCosmeticScreen extends ApexScreen {
    private final GuiScreen previous;
    private final List<JsonObject> items = new ArrayList<JsonObject>();
    private ModelPlayer model = new ModelPlayer(0, false);
    private ResourceLocation ownSkin;
    private int x, y, w, h, listWidth, offset, category, selected, dragX, uiWidth, uiHeight;private int cols,rows,cardWidth,cardHeight,gridX,gridY;private GuiTextField search;private String query="";
    private float uiScale;
    private float rotation = -18;
    private boolean busy, confirm, dragging, authenticated;
    private long balance;
    private String status = "", categoryId = "all";
    private final String[] categories = {"all", "wings", "hat", "aura", "cape", "owned"};
    ApexCosmeticScreen(GuiScreen previous) { this.previous = previous; for (JsonObject item : ApexCosmetics.CATALOG.values()) items.add(ClientPreferences.copy(item)); }
    public void initGui() {
        super.initGui(); uiScale = 2f / new ScaledResolution(mc).getScaleFactor(); uiWidth = Math.round(width / uiScale); uiHeight = Math.round(height / uiScale); w = Math.min(740, uiWidth - 32); h = Math.min(410, uiHeight - 32); x = (uiWidth - w) / 2; y = (uiHeight - h) / 2; listWidth = (int) (w * .61);
        gridX=x+48;gridY=y+68;cols=Math.max(2,(listWidth-58)/84);rows=Math.max(1,(h-109)/88);cardWidth=(listWidth-60)/cols;cardHeight=(h-109)/rows;
        search=new GuiTextField(100,fontRendererObj,gridX+22,y+45,listWidth-90,12);search.setEnableBackgroundDrawing(false);search.setMaxStringLength(48);search.setText(query);org.lwjgl.input.Keyboard.enableRepeatEvents(true);
        buttonList.clear();buttonList.add(new ApexButton(90,x+w-31,y+10,20,20,"×").quiet());
        String[] icons={"grid","wings","crown","spark","cape","check"};String[] names={ApexI18n.tr("Всё"),ApexI18n.tr("Крылья"),ApexI18n.tr("Шапки"),ApexI18n.tr("Ауры"),ApexI18n.tr("Плащи"),ApexI18n.tr("Моя коллекция")};
        for(int i=0;i<6;i++)buttonList.add(new ApexButton(i,x+9,y+43+i*34,28,27,"",category==i).icon(icons[i],names[i]));
        buttonList.add(new ApexButton(91,x+listWidth+20,y+h-55,w-listWidth-40,25,ApexI18n.tr("Выберите предмет"),true));
        buttonList.add(new ApexButton(92,x+listWidth-68,y+h-30,24,21,"↑").quiet());buttonList.add(new ApexButton(93,x+listWidth-38,y+h-30,24,21,"↓").quiet());
        if (!authenticated && !busy) request("cosmetics", null);
    }
    private List<JsonObject> visible() {
        List<JsonObject> result = new ArrayList<JsonObject>();
        for (JsonObject item : items) if ((categoryId.equals("all") || categoryId.equals(item.get("category").getAsString()) || categoryId.equals("owned") && flag(item, "owned"))&&itemTitle(item).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) result.add(item);
        return result;
    }
    private JsonObject current() { List<JsonObject> visible = visible(); return visible.isEmpty() ? null : visible.get(Math.max(0, Math.min(selected, visible.size() - 1))); }
    private String itemTitle(JsonObject item){String title=LauncherBridge.value(item,"title","");return LauncherBridge.value(item,"slug","").startsWith("ws_")?title:ApexI18n.tr(title);}
    private boolean flag(JsonObject item, String key) { return item.has(key) && item.get(key).getAsBoolean(); }
    private void request(String action, JsonObject args) {
        if (busy) return; busy = true;
        ApexClientFeatures.instance.request(action, args, (data, error) -> {
            busy = false; confirm = false;
            if (error != null) { status = error; return; }
            String selectedSlug = current() == null ? "" : current().get("slug").getAsString();
            items.clear(); for (JsonElement value : LauncherBridge.array(data, "items")) items.add(value.getAsJsonObject());
            String skinUrl = LauncherBridge.value(data, "skin_url", "");
            if (skinUrl.matches("https://mc-apex\\.ru/api/players/[0-9]+/skin\\?v=[0-9]+")) {
                ownSkin = new ResourceLocation("apex", "preview/skin-" + Integer.toHexString(skinUrl.hashCode()));
                if (mc.getTextureManager().getTexture(ownSkin) == null) mc.getTextureManager().loadTexture(ownSkin, new net.minecraft.client.renderer.ThreadDownloadImageData(null, skinUrl, DefaultPlayerSkin.getDefaultSkinLegacy(), new net.minecraft.client.renderer.ImageBufferDownload()));
                model = new ModelPlayer(0, LauncherBridge.value(data, "skin_model", "classic").equals("slim"));
            }
            List<String> workshopSlugs=new ArrayList<String>();for(JsonObject value:items)if(LauncherBridge.value(value,"slug","").startsWith("ws_"))workshopSlugs.add(value.get("slug").getAsString());ApexWorkshopModels.fetch(workshopSlugs);
            balance = data.has("balance") ? data.get("balance").getAsLong() : 0; authenticated = true;
            List<JsonObject> visible = visible(); for (int i = 0; i < visible.size(); i++) if (visible.get(i).get("slug").getAsString().equals(selectedSlug)) selected = i;
            status = action.equals("cosmeticPurchase") ? ApexI18n.tr("Покупка в коллекции. Можно надеть.") : action.equals("cosmeticEquip") ? ApexI18n.tr("Сохранено") : "";
        });
    }
    protected void actionPerformed(GuiButton b) throws IOException {

        if (b.id == 90) { mc.displayGuiScreen(previous); return; }
        if (b.id < 6) { category = b.id; categoryId = categories[category]; selected = offset = 0; confirm = false; initGui(); return; }
        if (b.id == 92 || b.id == 93) { offset = Math.max(0, Math.min(Math.max(0, visible().size() - cols), offset + (b.id == 92 ? -cols : cols))); return; }
        if (b.id != 91 || busy || current() == null) return;
        if (!authenticated) { request("cosmetics", null); return; }
        JsonObject item = current(), args = new JsonObject();
        if (flag(item, "owned")) {
            args.addProperty("category", item.get("category").getAsString()); args.add("slug", flag(item, "equipped") ? JsonNull.INSTANCE : item.get("slug")); request("cosmeticEquip", args);
        } else if (confirm) {
            args.add("slug", item.get("slug")); args.add("expected_price", item.get("price")); request("cosmeticPurchase", args);
        } else { confirm = true; status = ApexI18n.tr("Подтвердите покупку. Предмет останется навсегда."); }
    }
    public void drawScreen(int mouseX, int mouseY, float partial) {
        int mx = (int) (mouseX / uiScale), my = (int) (mouseY / uiScale);
        GlStateManager.pushMatrix(); GlStateManager.scale(uiScale, uiScale, 1);
        GlStateManager.disableDepth(); GlStateManager.depthMask(false);
        if (mc.theWorld == null) ApexTheme.background(uiWidth, uiHeight); else ApexTheme.rect(0, 0, uiWidth, uiHeight, 0x770B0910); ApexTheme.panel(x, y, w, h);
        ApexTheme.BOLD.draw(ApexI18n.tr("Косметика"),x+48,y+17,0xEEE9F5);ApexTheme.logo(x+12,y+13,20);
        ApexTheme.TEXT.draw(authenticated?money(balance)+" ApexCoin":ApexI18n.tr("Войдите в APEX Client"),x+listWidth+20,y+18,0xCDB4F2);
        ApexTheme.rect(x+listWidth,y+40,1,h-53,0x285F5669);ApexTheme.rect(x+42,y+40,1,h-53,0x285F5669);
        ApexTheme.round(gridX,y+39,listWidth-58,22,3,search.isFocused()?0x885B4C70:0x552B2832);ApexTheme.icon("search",gridX+6,y+44,11,0xB6ADBF);search.drawTextBox();if(query.isEmpty()&&!search.isFocused())ApexTheme.TEXT.draw(ApexI18n.tr("Найти косметику"),gridX+22,y+44,0x8E879A);
        List<JsonObject> visible = visible(); offset = Math.min(offset, Math.max(0, visible.size() - 1));
        for (int slot = 0; slot < cols * rows && offset + slot < visible.size(); slot++) {
            int index=offset+slot,cx=gridX+(slot%cols)*cardWidth,cy=gridY+slot/cols*cardHeight;
            JsonObject item = visible.get(index); boolean chosen = index == selected;
            ApexTheme.round(cx, cy, cardWidth-7,cardHeight-7,4,chosen?0x997D648D:0x355D5666);
            ApexTheme.round(cx+.5f,cy+.5f,cardWidth-8,cardHeight-8,3.5f,chosen?0xA0231D2D:0x70121117);
            int iconScale = Math.min(24, (cardHeight - 42) / 2), iconCenter = cy + 5 + (cardHeight - 42) / 2;
            int iconBottom = iconCenter + (int) ((item.get("category").getAsString().equals("hat") ? .75 : -.35) * iconScale);
            clip(cx + 2, cy + 3, cardWidth - 4, cardHeight - 38);
            preview(cx + (cardWidth-7) / 2, iconBottom, iconScale, Collections.singletonList(item.get("slug").getAsString()), false, -25);
            ApexTheme.unclip();
            ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(itemTitle(item), cardWidth - 20), cx + 7, cy + cardHeight - 30, 0xE2D9EC);
            String price = flag(item, "equipped") ? ApexI18n.tr("Надето") : flag(item, "owned") ? ApexI18n.tr("В коллекции") : money(item.get("price").getAsLong()) + " AC";
            ApexTheme.TEXT.draw(price, cx + 7, cy + cardHeight - 19, flag(item, "owned") ? 0xB9CCBC : 0xAF9FC4);
        }
        JsonObject item = current();
        if (item != null) {
            List<String> outfit = new ArrayList<String>(); String chosenCategory = item.get("category").getAsString();
            for (JsonObject owned : items) if (flag(owned, "equipped") && !owned.get("category").getAsString().equals(chosenCategory)) outfit.add(owned.get("slug").getAsString());
            outfit.add(item.get("slug").getAsString());
            int rightX = x + listWidth, previewWidth = w - listWidth;
            clip(rightX+2,y+41,previewWidth-4,h-135);
            preview(rightX+previewWidth/2,y+h-98,Math.min((int)((previewWidth-26)/3.3),(h-147)/2),outfit,true,rotation);ApexTheme.unclip();
            ApexTheme.BOLD.centered(ApexTheme.BOLD.trim(itemTitle(item), previewWidth - 26), rightX + previewWidth / 2, y + h - 84, 0xEAE1F3);
            ApexTheme.TEXT.centered(ApexI18n.tr("Потяни, чтобы повернуть"), rightX + previewWidth / 2, y + h - 70, 0x8F819E);
            for (GuiButton button : buttonList) if (button.id == 91) {
                button.enabled = !busy && (authenticated || LauncherBridge.available());
                button.displayString = busy ? ApexI18n.tr("Загрузка…") : !authenticated ? ApexI18n.tr("Войти через клиент") : flag(item, "owned") ? flag(item, "equipped") ? ApexI18n.tr("Снять") : ApexI18n.tr("Надеть") : (confirm ? ApexI18n.tr("Подтвердить · ") : ApexI18n.tr("Купить · ")) + money(item.get("price").getAsLong()) + " AC";
            }
        }
        if(!status.isEmpty())ApexTheme.TEXT.draw(ApexTheme.TEXT.trim(status,w-listWidth-30),x+listWidth+15,y+h-18,0xBCADC9);
        super.drawScreen(mx,my,partial);for(GuiButton b:buttonList)if(b instanceof ApexButton&&b.id<6&&ApexTheme.inside(mx,my,b.xPosition,b.yPosition,b.width,b.height)){String tip=((ApexButton)b).hint;if(tip!=null){int tw=(int)ApexTheme.TEXT.width(tip)+12;ApexTheme.round(b.xPosition+32,b.yPosition+4,tw,18,3,0xF019161F);ApexTheme.TEXT.draw(tip,b.xPosition+38,b.yPosition+7,0xE2DBEE);}}GlStateManager.popMatrix();
    }
    ModelPlayer previewModel(){return model;}
    ResourceLocation previewSkin(){return ownSkin==null?DefaultPlayerSkin.getDefaultSkinLegacy():ownSkin;}
    private void clip(int cx, int cy, int cw, int ch) {
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glScissor(cx * 2, mc.displayHeight - (cy + ch) * 2, cw * 2, ch * 2);
    }
    private String money(long value) { return String.format(Locale.ROOT, "%,d", value).replace(',', ' '); }
    private void preview(int px, int bottom, int scale, List<String> outfit, boolean mannequin, float yaw) {
        GlStateManager.pushMatrix(); GlStateManager.translate(px, bottom - (mannequin ? 1.5 * scale : .15 * scale), 80);
        GlStateManager.scale(scale, scale, -scale); GlStateManager.rotate(yaw, 0, 1, 0);
        GlStateManager.enableDepth(); GlStateManager.depthMask(true); GlStateManager.enableRescaleNormal();
        if (mannequin) {
            ResourceLocation skin = mc.thePlayer != null ? mc.thePlayer.getLocationSkin() : ownSkin != null ? ownSkin : DefaultPlayerSkin.getDefaultSkinLegacy();
            mc.getTextureManager().bindTexture(skin); GlStateManager.color(1, 1, 1, 1); RenderHelper.enableStandardItemLighting();
            for (ModelRenderer part : new ModelRenderer[]{model.bipedHead, model.bipedHeadwear, model.bipedBody, model.bipedLeftArm, model.bipedRightArm, model.bipedLeftLeg, model.bipedRightLeg, model.bipedBodyWear, model.bipedLeftArmwear, model.bipedRightArmwear, model.bipedLeftLegwear, model.bipedRightLegwear}) part.render(.0625f);
            RenderHelper.disableStandardItemLighting();
        }
        ApexCosmeticModels.render(outfit, model, true);
        GlStateManager.disableRescaleNormal(); GlStateManager.disableDepth(); GlStateManager.depthMask(false); GlStateManager.color(1, 1, 1, 1); GlStateManager.popMatrix();
    }
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        mx = (int) (mx / uiScale); my = (int) (my / uiScale);
        super.mouseClicked(mx, my, button); if (button != 0) return;
        if (mx > x + listWidth && my > y + 48 && my < y + h - 98) { dragging = true; dragX = mx; }
        search.mouseClicked(mx,my,button);
        for (int slot = 0; slot < cols * rows; slot++) if (offset + slot < visible().size() && ApexTheme.inside(mx, my, gridX+slot%cols*cardWidth,gridY+slot/cols*cardHeight,cardWidth-7,cardHeight-7)) { selected = offset + slot; confirm = false; status = ""; }
    }
    protected void mouseClickMove(int mx, int my, int button, long elapsed) { mx = (int) (mx / uiScale); if (dragging) { rotation += (mx - dragX) * 1.5f; dragX = mx; } }
    protected void mouseReleased(int mx, int my, int button) { dragging = false; super.mouseReleased((int) (mx / uiScale), (int) (my / uiScale), button); }
    public void handleMouseInput() throws IOException { super.handleMouseInput(); int wheel = Mouse.getEventDWheel(); if (wheel != 0) offset = Math.max(0, Math.min(Math.max(0, visible().size() - cols), offset + (wheel > 0 ? -cols : cols))); }
    protected void keyTyped(char c,int key)throws IOException{if(key==1){mc.displayGuiScreen(previous);return;}if(search.textboxKeyTyped(c,key)){query=search.getText();selected=offset=0;confirm=false;}}
    public void updateScreen(){if(search!=null)search.updateCursorCounter();}
    public void onGuiClosed(){org.lwjgl.input.Keyboard.enableRepeatEvents(false);super.onGuiClosed();}
}
