package ru.mcapex.mod.forge;

/** A continuous 48-second composition. Snow wraps beyond the clipped screen edges. */
final class ApexMenuBackdrop {
    private static final long ORIGIN = System.nanoTime();
    static void draw(int width, int height) {
        double phase = ((System.nanoTime() - ORIGIN) / 1e9 % 48) / 48;
        double angle = phase * Math.PI * 2;
        int margin = Math.max(18, width / 40);
        double dx = Math.sin(angle) * margin * .45, dy = Math.cos(angle) * margin * .3;
        net.minecraft.client.Minecraft.getMinecraft().getTextureManager().bindTexture(ApexTheme.BACKGROUND);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER,org.lwjgl.opengl.GL11.GL_LINEAR);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER,org.lwjgl.opengl.GL11.GL_LINEAR);
        net.minecraft.client.renderer.GlStateManager.pushMatrix();net.minecraft.client.renderer.GlStateManager.translate(dx,dy,0);
        ApexTheme.image(ApexTheme.BACKGROUND, -margin, -margin, width + margin * 2, height + margin * 2);
        net.minecraft.client.renderer.GlStateManager.popMatrix();
        ApexTheme.rect(0, 0, width, height, 0x4D100E19);
        for (int i = 0; i < 38; i++) {
            double seed = ((i * 73 + 19) % 101) / 101d;
            double cycle = (phase * (1 + i % 2) + seed) % 1;
            float x = (float) (((i * 139 + 37) % 997) / 997d * width + Math.sin(angle + i) * 8);
            float y = (float) (cycle * (height + 32) - 16);
            int alpha = 45 + i % 4 * 16;
            ApexTheme.round(x, y, i % 3 == 0 ? 2 : 1, i % 3 == 0 ? 2 : 1, 1, alpha << 24 | 0xEEE8FF);
        }
    }
}
