package net.minecraft.client.gui;

import rip.tempest.interfaces.menu.MenuTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

public class GuiButton extends Gui
{
    protected static final ResourceLocation buttonTextures = new ResourceLocation("textures/gui/widgets.png");
    protected int width;
    protected int height;
    public int xPosition;
    public int yPosition;
    public String displayString;
    public int id;
    public boolean enabled;
    public boolean visible;
    protected boolean hovered;
    private final float[] lineBounds = new float[4];
    private float lineHover;
    private long lineFrame;

    public GuiButton(int buttonId, int x, int y, String buttonText)
    {
        this(buttonId, x, y, 200, 20, buttonText);
    }

    public GuiButton(int buttonId, int x, int y, String buttonText, boolean enabled)
    {
        this(buttonId, x, y, 200, 20, buttonText, enabled);
    }

    public GuiButton(int buttonId, int x, int y, int widthIn, int heightIn, String buttonText)
    {
        this.width = 200;
        this.height = 20;
        this.enabled = true;
        this.visible = true;
        this.id = buttonId;
        this.xPosition = x;
        this.yPosition = y;
        this.width = widthIn;
        this.height = heightIn;
        this.displayString = buttonText;
    }

    public GuiButton(int buttonId, int x, int y, int widthIn, int heightIn, String buttonText, boolean enabled)
    {
        this.width = 200;
        this.height = 20;
        this.enabled = enabled;
        this.visible = true;
        this.id = buttonId;
        this.xPosition = x;
        this.yPosition = y;
        this.width = widthIn;
        this.height = heightIn;
        this.displayString = buttonText;
    }

    protected int getHoverState(boolean mouseOver)
    {
        int i = 1;

        if (!this.enabled)
        {
            i = 0;
        }
        else if (mouseOver)
        {
            i = 2;
        }

        return i;
    }

    public void drawButton(Minecraft mc, int mouseX, int mouseY)
    {
        if (this.visible)
        {
            if (MenuTheme.lineScreen())
            {
                this.drawLineButton(mc, mouseX, mouseY);
                return;
            }

            FontRenderer fontrenderer = mc.fontRendererObj;
            mc.getTextureManager().bindTexture(buttonTextures);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
            int i = this.getHoverState(this.hovered);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.blendFunc(770, 771);
            this.drawTexturedModalRect(this.xPosition, this.yPosition, 0, 46 + i * 20, this.width / 2, this.height);
            this.drawTexturedModalRect(this.xPosition + this.width / 2, this.yPosition, 200 - this.width / 2, 46 + i * 20, this.width / 2, this.height);
            this.mouseDragged(mc, mouseX, mouseY);
            int j = 14737632;

            if (!this.enabled)
            {
                j = 10526880;
            }
            else if (this.hovered)
            {
                j = 16777120;
            }

            this.drawCenteredString(fontrenderer, this.displayString, this.xPosition + this.width / 2, this.yPosition + (this.height - 8) / 2, j);
        }
    }

    private void drawLineButton(Minecraft mc, int mouseX, int mouseY)
    {
        MenuTheme.beginFrame();
        this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
        long now = Minecraft.getSystemTime();
        float delta = this.lineFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lineFrame) / 1000.0F);
        this.lineFrame = now;
        this.lineHover = MenuTheme.approach(this.lineHover, this.hovered && this.enabled ? 1.0F : 0.0F, delta * 8.0F);
        MenuTheme.set(this.lineBounds, this.xPosition, this.yPosition, this.width, this.height);
        MenuTheme.button(this.lineBounds, "", null, MenuTheme.Kind.PLAIN, this.lineHover, this.enabled, 1.0F);
        this.mouseDragged(mc, mouseX, mouseY);
        float textWidth = MenuTheme.wordsWidth(this.displayString, true);
        float textX = this.xPosition + Math.max(3.0F, (this.width - textWidth) / 2.0F);
        int rgb = MenuTheme.mix(new java.awt.Color(MenuTheme.TEXT_SECONDARY), java.awt.Color.WHITE, MenuTheme.easeOut(this.lineHover)).getRGB();
        MenuTheme.drawWords(this.displayString, textX, this.yPosition + (this.height - 8) / 2.0F, this.width - 6.0F, true, MenuTheme.text(rgb, this.enabled ? 1.0F : 0.4F));
        GlStateManager.resetColor();
    }

    protected void mouseDragged(Minecraft mc, int mouseX, int mouseY)
    {
    }

    public void mouseReleased(int mouseX, int mouseY)
    {
    }

    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY)
    {
        return this.enabled && this.visible && mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
    }

    public boolean isMouseOver()
    {
        return this.hovered;
    }

    public void drawButtonForegroundLayer(int mouseX, int mouseY)
    {
    }

    public void playPressSound(SoundHandler soundHandlerIn)
    {
        soundHandlerIn.playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
    }

    public int getButtonWidth()
    {
        return this.width;
    }

    public void setWidth(int width)
    {
        this.width = width;
    }
}
