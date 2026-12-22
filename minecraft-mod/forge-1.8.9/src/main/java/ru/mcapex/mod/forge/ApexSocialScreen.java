package ru.mcapex.mod.forge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class ApexSocialScreen extends ApexScreen {
    private static final long REFRESH_MS = 8000;
    private static final int ROW_HEIGHT = 33;
    private static final int LINE_HEIGHT = 11;
    private final GuiScreen previous;
    private final TreeMap<Integer, JsonObject> messages = new TreeMap<>();
    private final List<Line> lines = new ArrayList<>();
    private final Map<Integer, String> drafts = new HashMap<>();
    private JsonArray rows = new JsonArray();
    private boolean friends, busy, closed, hasOlder, openingClient;
    private int selected = -1, offset, chatOffset, replyId;
    private String title = "", status = "", me = "", replyAuthor = "";
    private GuiTextField input;
    private long refreshed;
    private int x, y, w, h, split;
    private GuiButton sendButton, olderButton;

    private static final class Line {
        final String text;
        final int color;
        final JsonObject message;
        Line(String text, int color, JsonObject message) {
            this.text = text;
            this.color = color;
            this.message = message;
        }
    }

    ApexSocialScreen(GuiScreen previous) { this.previous = previous; }

    @Override public void initGui() {
        super.initGui();
        Keyboard.enableRepeatEvents(true);
        closed = false;
        w = Math.min(650, width - 18);
        h = Math.min(380, height - 18);
        x = (width - w) / 2;
        y = (height - h) / 2;
        split = x + Math.min(160, w / 3);
        String draft = input == null ? "" : input.getText();
        input = new GuiTextField(0, fontRendererObj, split + 11, y + h - 31, x + w - split - 61, 20);
        input.setMaxStringLength(2000);
        input.setText(draft);
        buttonList.clear();
        int half = (split - x - 24) / 2;
        buttonList.add(new ApexButton(1, x + 9, y + 34, half, 20, ApexI18n.tr("Друзья")));
        buttonList.add(new ApexButton(2, x + 15 + half, y + 34, half, 20, ApexI18n.tr("Чаты")));
        sendButton = new ApexButton(3, x + w - 42, y + h - 31, 32, 20, "→");
        buttonList.add(sendButton);
        buttonList.add(new ApexButton(4, x + w - 29, y + 8, 20, 20, "×"));
        int clientWidth = Math.min(w / 3, 104);
        buttonList.add(new ApexButton(5, x + w - 35 - clientWidth, y + 8, clientWidth, 20, "APEX Client ↗"));
        olderButton = new ApexButton(6, split + 11, y + 34, Math.min(126, x + w - split - 22), 17, ApexI18n.tr("Ранние сообщения"));
        buttonList.add(olderButton);
        rebuildLines();
        LauncherBridge.request("account", null, (data, error) -> mc.addScheduledTask(() -> {
            if (closed || error != null || !data.has("user") || !data.get("user").isJsonObject()) return;
            me = LauncherBridge.value(data.getAsJsonObject("user"), "username", "");
            if (selected >= 0) rows.forEach(item -> {
                JsonObject row = item.getAsJsonObject();
                if (!friends && row.get("id").getAsInt() == selected) title = conversationTitle(row);
            });
        }));
        loadRows();
    }

    private void request(String action, JsonObject args, LauncherBridge.Callback done) {
        if (busy) return;
        busy = true;
        refreshed = System.currentTimeMillis();
        LauncherBridge.request(action, args, (data, error) -> mc.addScheduledTask(() -> {
            busy = false;
            if (closed || mc.currentScreen != this) return;
            status = error == null ? "" : error;
            if (error == null) done.done(data, null);
        }));
    }

    private void loadRows() {
        request(friends ? "friends" : "conversations", null, (data, error) -> {
            rows = LauncherBridge.array(data, friends ? "friends" : "conversations");
            offset = Math.min(offset, Math.max(0, rows.size() - visibleRows()));
        });
    }

    private void loadChat(boolean older) {
        if (selected < 0 || (older && messages.isEmpty())) return;
        JsonObject args = new JsonObject();
        args.addProperty("id", selected);
        if (older) args.addProperty("before", messages.firstKey());
        request("history", args, (data, error) -> {
            JsonArray fresh = LauncherBridge.array(data, "messages");
            TreeMap<Integer, JsonObject> updated = new TreeMap<>(messages);
            if (!older) {
                if (fresh.size() == 0) updated.clear();
                else updated.tailMap(fresh.get(0).getAsJsonObject().get("id").getAsInt()).clear();
            }
            for (JsonElement entry : fresh) {
                JsonObject message = entry.getAsJsonObject();
                updated.put(message.get("id").getAsInt(), message);
            }
            if (older || messages.isEmpty() || updated.size() == fresh.size()) {
                hasOlder = data.has("has_more") && data.get("has_more").getAsBoolean();
            }
            if (!messages.equals(updated)) {
                messages.clear();
                messages.putAll(updated);
                rebuildLines();
            }
        });
    }

    private void openClient() {
        if (openingClient) return;
        JsonObject target = new JsonObject();
        if (selected > 0) target.addProperty("id", selected);
        openingClient = true;
        LauncherBridge.request("openMessenger", target, (data, error) -> mc.addScheduledTask(() -> {
            openingClient = false;
            if (closed || mc.currentScreen != this || error == null) return;
            status = error;
        }));
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 4) mc.displayGuiScreen(previous);
        if (button.id == 5) openClient();
        if (busy) return;
        if (button.id == 1 || button.id == 2) {
            boolean next = button.id == 1;
            if (friends != next) {
                switchChat(-1, "");
                friends = next;
                offset = 0;
                rows = new JsonArray();
                loadRows();
            }
        }
        if (button.id == 3) send();
        if (button.id == 6) loadChat(true);
    }

    private void switchChat(int id, String label) {
        if (selected > 0) drafts.put(selected, input.getText());
        selected = id;
        title = label;
        replyId = 0;
        chatOffset = 0;
        hasOlder = false;
        messages.clear();
        lines.clear();
        input.setText(drafts.getOrDefault(id, ""));
        input.setFocused(id > 0);
        if (id > 0) loadChat(false);
    }

    private void send() {
        if (selected < 0 || busy || input.getText().trim().isEmpty()) return;
        String body = input.getText();
        JsonObject args = new JsonObject();
        args.addProperty("id", selected);
        args.addProperty("body", body);
        if (replyId > 0) args.addProperty("reply", replyId);
        request("send", args, (data, error) -> {
            if (input.getText().equals(body)) input.setText("");
            if (data.has("message")) {
                JsonObject message = data.getAsJsonObject("message");
                messages.put(message.get("id").getAsInt(), message);
                rebuildLines();
            }
            replyId = 0;
            chatOffset = 0;
        });
    }

    private int visibleRows() { return Math.max(1, (h - 88) / ROW_HEIGHT); }
    private int visibleLines() { return Math.max(1, (h - 122) / LINE_HEIGHT); }
    private int lineEnd() { return Math.max(0, lines.size() - chatOffset); }
    private int lineStart() { return Math.max(0, lineEnd() - visibleLines()); }

    @Override protected void mouseClicked(int mx, int my, int button) throws IOException {
        super.mouseClicked(mx, my, button);
        input.mouseClicked(mx, my, button);
        if (button == 1 && selected > 0 && mx > split && mx < x + w && my >= y + 57) {
            int at = lineStart() + (my - y - 57) / LINE_HEIGHT;
            if (!busy && at < lineEnd() && lines.get(at).message != null) {
                JsonObject message = lines.get(at).message;
                int id = message.get("id").getAsInt();
                replyId = replyId == id ? 0 : id;
                replyAuthor = author(message);
                input.setFocused(true);
            }
            return;
        }
        if (button != 0 || busy || mx < x + 9 || mx >= split || my < y + 60) return;
        int index = offset + (my - y - 60) / ROW_HEIGHT;
        if (index >= rows.size() || index >= offset + visibleRows()) return;
        JsonObject row = rows.get(index).getAsJsonObject();
        int id = row.get("id").getAsInt();
        if (friends) {
            JsonObject args = new JsonObject();
            args.addProperty("userId", id);
            request("direct", args, (data, error) -> switchChat(data.getAsJsonObject("conversation").get("id").getAsInt(),
                    LauncherBridge.value(row, "username", ApexI18n.tr("Игрок"))));
        } else if (selected != id) {
            switchChat(id, conversationTitle(row));
        }
    }

    private String conversationTitle(JsonObject row) {
        String name = LauncherBridge.value(row, "title", "");
        if (!name.isEmpty()) return name;
        if (row.has("clan") && row.get("clan").isJsonObject()) {
            return LauncherBridge.value(row.getAsJsonObject("clan"), "name", ApexI18n.tr("Клан"));
        }
        for (JsonElement player : LauncherBridge.array(row, "users")) {
            String username = LauncherBridge.value(player.getAsJsonObject(), "username", "");
            if (!username.equals(me)) return username;
        }
        return ApexI18n.tr("Диалог");
    }

    private static String author(JsonObject message) {
        if (message.has("user") && message.get("user").isJsonObject()) {
            return clean(LauncherBridge.value(message.getAsJsonObject("user"), "username", ""));
        }
        return "";
    }

    private static String clean(String value) { return value.replace('§', ' '); }

    private void rebuildLines() {
        lines.clear();
        for (JsonObject message : messages.values()) {
            String author = author(message);
            lines.add(new Line(author, 0xC8ABF5, message));
            if (message.has("reply_to") && message.get("reply_to").isJsonObject()) {
                JsonObject quote = message.getAsJsonObject("reply_to");
                String preview = "↪ " + author(quote) + " · " + clean(LauncherBridge.value(quote, "body", "")).replace('\n', ' ');
                lines.add(new Line(fontRendererObj.trimStringToWidth(preview, x + w - split - 24), 0x9E91AD, message));
            }
            String body = clean(LauncherBridge.value(message, "body", ""));
            if (body.isEmpty()) body = ApexI18n.tr("[Вложение в APEX Client]");
            for (String line : fontRendererObj.listFormattedStringToWidth(body, x + w - split - 24)) {
                lines.add(new Line(line, 0xF1EDF8, message));
            }
            lines.add(new Line("", 0, null));
        }
        chatOffset = Math.min(chatOffset, Math.max(0, lines.size() - visibleLines()));
    }

    @Override protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (replyId != 0) replyId = 0;
            else mc.displayGuiScreen(previous);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            send();
        } else input.textboxKeyTyped(c, key);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int direction = wheel > 0 ? 1 : -1;
        if (mx < split) offset = Math.max(0, Math.min(rows.size() - visibleRows(), offset - direction * 2));
        else chatOffset = Math.max(0, Math.min(lines.size() - visibleLines(), chatOffset + direction * 4));
    }

    @Override public void updateScreen() {
        input.updateCursorCounter();
        if (!busy && System.currentTimeMillis() - refreshed > REFRESH_MS) {
            refreshed = System.currentTimeMillis();
            if (selected < 0) loadRows();
            else if (chatOffset == 0) loadChat(false);
        }
    }

    @Override public void drawScreen(int mx, int my, float partial) {
        backdrop();
        ApexTheme.panel(x, y, w, h);
        drawRect(x + 1, y + 29, x + w - 1, y + 30, 0xFF353042);
        drawRect(split, y + 30, split + 1, y + h - 1, 0xFF353042);
        fontRendererObj.drawString(ApexI18n.tr("Сообщения"), x + 10, y + 13, 0xE2CCFF);
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(clean(title), Math.max(0, x + w - split - 151)),
                split + 11, y + 13, 0xF1EDF8);
        for (int i = offset; i < Math.min(rows.size(), offset + visibleRows()); i++) {
            JsonObject row = rows.get(i).getAsJsonObject();
            int ry = y + 60 + (i - offset) * ROW_HEIGHT;
            boolean hover = mx >= x + 9 && mx < split - 7 && my >= ry && my < ry + 30;
            boolean active = !friends && row.get("id").getAsInt() == selected;
            drawRect(x + 9, ry, split - 7, ry + 30, active ? 0xFF3B2A54 : hover ? 0xFF2D263A : 0xFF211D2B);
            String label = friends ? LauncherBridge.value(row, "username", ApexI18n.tr("Игрок")) : conversationTitle(row);
            fontRendererObj.drawString(fontRendererObj.trimStringToWidth(clean(label), split - x - 40), x + 15, ry + 5, 0xF1EDF8);
            if (!friends && row.has("last_message") && row.get("last_message").isJsonObject()) {
                String preview = clean(LauncherBridge.value(row.getAsJsonObject("last_message"), "body", "")).replace('\n', ' ');
                fontRendererObj.drawString(fontRendererObj.trimStringToWidth(preview, split - x - 29), x + 15, ry + 17, 0xAA9DBB);
            }
            if (!friends && !active && row.has("unread_count") && row.get("unread_count").getAsInt() > 0) {
                drawRect(split - 16, ry + 6, split - 12, ry + 10, 0xFFBA97FF);
            }
        }
        if (rows.size() == 0) {
            fontRendererObj.drawString(busy ? ApexI18n.tr("Загрузка…") : ApexI18n.tr("Здесь пока пусто"), x + 13, y + 63, 0xA69AAD);
        }
        int start = lineStart(), end = lineEnd();
        for (int i = start; i < end; i++) {
            Line line = lines.get(i);
            fontRendererObj.drawString(line.text, split + 11, y + 57 + (i - start) * LINE_HEIGHT, line.color);
        }
        if (selected < 0) fontRendererObj.drawString(ApexI18n.tr("Выберите друга или диалог"), split + 11, y + 58, 0xA69AAD);
        String footer = !status.isEmpty() ? status : replyId > 0 ? "↪ " + replyAuthor : "";
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(footer, x + w - split - 22),
                split + 11, y + h - 45, status.isEmpty() ? 0xC8ABF5 : 0xF2A5B1);
        input.setEnabled(selected > 0);
        input.drawTextBox();
        sendButton.enabled = selected > 0 && !busy && !input.getText().trim().isEmpty();
        olderButton.visible = hasOlder;
        olderButton.enabled = !busy;
        super.drawScreen(mx, my, partial);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void onGuiClosed() { closed = true; Keyboard.enableRepeatEvents(false); super.onGuiClosed(); }
}
