package net.minecraft.client.gui;

import com.google.common.collect.Lists;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class GuiNewChat extends Gui
{
    private static final Logger logger = LogManager.getLogger();
    private final Minecraft mc;
    private final List<String> sentMessages = Lists.newArrayList();
    private final List<ChatLine> chatLines = Lists.newArrayList();
    private final List<ChatLine> drawnChatLines = Lists.newArrayList();
    private int scrollPos;
    private boolean isScrolled;

    private static final long ENTRANCE_MS = 220L;
    private float chatOpenAnim = 0.0F;
    private float smoothYShift = 0.0F;
    private long lastAnimMs = System.currentTimeMillis();

    private static final int SELECTION_COLOR = 0x703A8DFF;
    private final java.util.Map<ChatLine, Integer> messageOf = new java.util.WeakHashMap<>();
    private int messageCounter;
    private boolean selecting, hasSelection;
    private int anchorLine, anchorChar, focusLine, focusChar;

    public GuiNewChat(Minecraft mcIn)
    {
        this.mc = mcIn;
    }

    public void drawChat(int updateCounter)
    {
        if (this.mc.gameSettings.chatVisibility != EntityPlayer.EnumChatVisibility.HIDDEN)
        {
            long now = System.currentTimeMillis();
            float dt = Math.min(0.1F, (now - this.lastAnimMs) / 1000.0F);
            this.lastAnimMs = now;
            float openTarget = this.getChatOpen() ? 1.0F : 0.0F;
            this.chatOpenAnim += (openTarget - this.chatOpenAnim) * Math.min(1.0F, dt * 12.0F);
            this.smoothYShift += (0.0F - this.smoothYShift) * Math.min(1.0F, dt * 14.0F);
            if (Math.abs(this.smoothYShift) < 0.15F) this.smoothYShift = 0.0F;

            int i = this.getLineCount();
            boolean flag = false;
            int j = 0;
            int k = this.drawnChatLines.size();
            float f = this.mc.gameSettings.chatOpacity * 0.9F + 0.1F;

            if (k > 0)
            {
                if (this.getChatOpen())
                {
                    flag = true;
                }

                float f1 = this.getChatScale();
                int l = MathHelper.ceiling_float_int((float)this.getChatWidth() / f1);
                GlStateManager.pushMatrix();
                GlStateManager.translate(2.0F, 20.0F, 0.0F);
                GlStateManager.scale(f1, f1, 1.0F);
                GlStateManager.translate(0.0F, this.smoothYShift, 0.0F);

                for (int i1 = 0; i1 + this.scrollPos < this.drawnChatLines.size() && i1 < i; ++i1)
                {
                    ChatLine chatline = this.drawnChatLines.get(i1 + this.scrollPos);

                    if (chatline != null)
                    {
                        int j1 = updateCounter - chatline.getUpdatedCounter();

                        if (j1 < 200 || this.chatOpenAnim > 0.01F)
                        {
                            double d0 = (double)j1 / 200.0D;
                            d0 = 1.0D - d0;
                            d0 = d0 * 10.0D;
                            d0 = MathHelper.clamp_double(d0, 0.0D, 1.0D);
                            d0 = d0 * d0;
                            int ageAlpha = (int)(255.0D * d0);

                            int l1 = (int)(ageAlpha + (255 - ageAlpha) * this.chatOpenAnim);

                            l1 = (int)((float)l1 * f);
                            ++j;

                            if (l1 > 3)
                            {
                                float appear = 1.0F;
                                long age = now - chatline.getCreatedMs();

                                if (age < ENTRANCE_MS)
                                {
                                    float p = (float)age / (float)ENTRANCE_MS;
                                    appear = 1.0F - (1.0F - p) * (1.0F - p);
                                }

                                int a = (int)(l1 * appear);

                                if (a > 3)
                                {
                                    int i2 = 0;
                                    int j2 = -i1 * 9;
                                    String s = chatline.getChatComponent().getFormattedText();
                                    int[] range = this.selectedRange(i1 + this.scrollPos, s);
                                    if (range != null && this.getChatOpen())
                                    {
                                        int x0 = this.mc.fontRendererObj.getStringWidth(s.substring(0, range[0]));
                                        int x1 = this.mc.fontRendererObj.getStringWidth(s.substring(0, range[1]));
                                        if (x1 > x0) drawRect(x0, j2 - 9, x1, j2, SELECTION_COLOR);
                                    }
                                    GlStateManager.enableBlend();
                                    this.mc.fontRendererObj.drawStringWithShadow(s, (float)i2, (float)(j2 - 8), 16777215 + (a << 24));
                                    GlStateManager.disableAlpha();
                                    GlStateManager.disableBlend();
                                }
                            }
                        }
                    }
                }

                if (flag)
                {
                    int k2 = this.mc.fontRendererObj.FONT_HEIGHT;
                    GlStateManager.translate(-3.0F, 0.0F, 0.0F);
                    int l2 = k * k2 + k;
                    int i3 = j * k2 + j;
                    int j3 = this.scrollPos * i3 / k;
                    int k1 = i3 * i3 / l2;

                    if (l2 != i3)
                    {
                        int k3 = j3 > 0 ? 170 : 96;
                        int l3 = this.isScrolled ? 13382451 : 3355562;
                        drawRect(0, -j3, 2, -j3 - k1, l3 + (k3 << 24));
                        drawRect(2, -j3, 1, -j3 - k1, 13421772 + (k3 << 24));
                    }
                }

                GlStateManager.popMatrix();
            }
        }
    }

    public void clearChatMessages()
    {
        this.clearSelection();
        this.drawnChatLines.clear();
        this.chatLines.clear();
        this.sentMessages.clear();
    }

    public void printChatMessage(IChatComponent chatComponent)
    {
        this.printChatMessageWithOptionalDeletion(chatComponent, 0);
    }

    public void printChatMessageWithOptionalDeletion(IChatComponent chatComponent, int chatLineId)
    {
        this.setChatLine(chatComponent, chatLineId, this.mc.ingameGUI.getUpdateCounter(), false);
        logger.info("[CHAT] " + chatComponent.getUnformattedText());
    }

    private void setChatLine(IChatComponent chatComponent, int chatLineId, int updateCounter, boolean displayOnly)
    {
        if (chatLineId != 0)
        {
            this.deleteChatLine(chatLineId);
        }

        int i = MathHelper.floor_float((float)this.getChatWidth() / this.getChatScale());
        List<IChatComponent> list = GuiUtilRenderComponents.splitText(chatComponent, i, this.mc.fontRendererObj, false, false);
        boolean flag = this.getChatOpen();
        int message = ++this.messageCounter;
        if (this.hasSelection)
        {
            this.anchorLine += list.size();
            this.focusLine += list.size();
        }

        for (IChatComponent ichatcomponent : list)
        {
            if (flag && this.scrollPos > 0)
            {
                this.isScrolled = true;
                this.scroll(1);
            }

            ChatLine drawn = new ChatLine(updateCounter, ichatcomponent, chatLineId);
            this.messageOf.put(drawn, message);
            this.drawnChatLines.add(0, drawn);
        }

        if (!displayOnly && this.scrollPos == 0 && !list.isEmpty())
        {
            this.smoothYShift = Math.min(27.0F, this.smoothYShift + list.size() * 9.0F);
        }

        while (this.drawnChatLines.size() > 100)
        {
            this.drawnChatLines.remove(this.drawnChatLines.size() - 1);
        }

        if (!displayOnly)
        {
            this.chatLines.add(0, new ChatLine(updateCounter, chatComponent, chatLineId));

            while (this.chatLines.size() > 100)
            {
                this.chatLines.remove(this.chatLines.size() - 1);
            }
        }
    }

    public void refreshChat()
    {
        this.clearSelection();
        this.drawnChatLines.clear();
        this.resetScroll();

        for (int i = this.chatLines.size() - 1; i >= 0; --i)
        {
            ChatLine chatline = this.chatLines.get(i);
            this.setChatLine(chatline.getChatComponent(), chatline.getChatLineID(), chatline.getUpdatedCounter(), true);
        }
    }

    public List<String> getSentMessages()
    {
        return this.sentMessages;
    }

    public void addToSentMessages(String message)
    {
        if (this.sentMessages.isEmpty() || !this.sentMessages.get(this.sentMessages.size() - 1).equals(message))
        {
            this.sentMessages.add(message);
        }
    }

    public void resetScroll()
    {
        this.scrollPos = 0;
        this.isScrolled = false;
    }

    public void scroll(int amount)
    {
        this.scrollPos += amount;
        int i = this.drawnChatLines.size();

        if (this.scrollPos > i - this.getLineCount())
        {
            this.scrollPos = i - this.getLineCount();
        }

        if (this.scrollPos <= 0)
        {
            this.scrollPos = 0;
            this.isScrolled = false;
        }
    }

    public IChatComponent getChatComponent(int mouseX, int mouseY)
    {
        if (!this.getChatOpen())
        {
            return null;
        }
        else
        {
            ScaledResolution scaledresolution = new ScaledResolution(this.mc);
            int i = scaledresolution.getScaleFactor();
            float f = this.getChatScale();
            int j = mouseX / i - 3;
            int k = mouseY / i - 27;
            j = MathHelper.floor_float((float)j / f);
            k = MathHelper.floor_float((float)k / f);

            if (j >= 0 && k >= 0)
            {
                int l = Math.min(this.getLineCount(), this.drawnChatLines.size());

                if (j <= MathHelper.floor_float((float)this.getChatWidth() / this.getChatScale()) && k < this.mc.fontRendererObj.FONT_HEIGHT * l + l)
                {
                    int i1 = k / this.mc.fontRendererObj.FONT_HEIGHT + this.scrollPos;

                    if (i1 >= 0 && i1 < this.drawnChatLines.size())
                    {
                        ChatLine chatline = this.drawnChatLines.get(i1);
                        int j1 = 0;

                        for (IChatComponent ichatcomponent : chatline.getChatComponent())
                        {
                            if (ichatcomponent instanceof ChatComponentText)
                            {
                                j1 += this.mc.fontRendererObj.getStringWidth(GuiUtilRenderComponents.func_178909_a(((ChatComponentText)ichatcomponent).getChatComponentText_TextValue(), false));

                                if (j1 > j)
                                {
                                    return ichatcomponent;
                                }
                            }
                        }
                    }

                    return null;
                }
                else
                {
                    return null;
                }
            }
            else
            {
                return null;
            }
        }
    }

    private int visibleLines()
    {
        return Math.max(0, Math.min(this.getLineCount(), this.drawnChatLines.size() - this.scrollPos));
    }

    private int[] chatPosition(int rawX, int rawY, boolean clamp)
    {
        if (this.drawnChatLines.isEmpty()) return null;
        int factor = new ScaledResolution(this.mc).getScaleFactor();
        float scale = this.getChatScale();
        float x = (rawX / (float) factor - 2.0F) / scale;
        float y = (rawY / (float) factor - 27.0F) / scale;
        int visible = this.visibleLines();
        if (visible <= 0) return null;
        int row = MathHelper.floor_float(y / 9.0F);
        float width = this.getChatWidth() / scale;
        if (!clamp && (x < 0 || x > width || y < 0 || row >= visible)) return null;
        row = MathHelper.clamp_int(row, 0, visible - 1);
        int line = row + this.scrollPos;
        String text = this.drawnChatLines.get(line).getChatComponent().getFormattedText();
        return new int[]{line, this.charAt(text, x)};
    }

    private int charAt(String text, float x)
    {
        int previous = 0;
        int previousWidth = 0;
        for (int i = 1; i <= text.length(); i++)
        {
            if (!this.boundary(text, i)) continue;
            int width = this.mc.fontRendererObj.getStringWidth(text.substring(0, i));
            if (x < (previousWidth + width) / 2.0F) return previous;
            previous = i;
            previousWidth = width;
        }
        return previous;
    }

    private boolean boundary(String text, int index)
    {
        if (index <= 0 || index >= text.length()) return true;
        return text.charAt(index - 1) != '\u00a7';
    }

    private boolean before(int lineA, int charA, int lineB, int charB)
    {
        return lineA > lineB || lineA == lineB && charA <= charB;
    }

    private int[] selectedRange(int line, String text)
    {
        if (!this.hasSelection) return null;
        boolean anchorFirst = this.before(this.anchorLine, this.anchorChar, this.focusLine, this.focusChar);
        int startLine = anchorFirst ? this.anchorLine : this.focusLine, startChar = anchorFirst ? this.anchorChar : this.focusChar;
        int endLine = anchorFirst ? this.focusLine : this.anchorLine, endChar = anchorFirst ? this.focusChar : this.anchorChar;
        if (line > startLine || line < endLine) return null;
        int from = line == startLine ? Math.min(startChar, text.length()) : 0;
        int to = line == endLine ? Math.min(endChar, text.length()) : text.length();
        return from < to ? new int[]{from, to} : null;
    }

    public boolean beginSelection(int rawX, int rawY)
    {
        int[] at = this.chatPosition(rawX, rawY, false);
        this.selecting = false;
        this.hasSelection = false;
        if (at == null) return false;
        this.anchorLine = this.focusLine = at[0];
        this.anchorChar = this.focusChar = at[1];
        this.selecting = true;
        this.hasSelection = true;
        return true;
    }

    public void dragSelection(int rawX, int rawY)
    {
        if (!this.selecting) return;
        int[] at = this.chatPosition(rawX, rawY, true);
        if (at == null) return;
        this.focusLine = at[0];
        this.focusChar = at[1];
    }

    public String endSelection()
    {
        if (!this.selecting) return null;
        this.selecting = false;
        String text = this.getSelectedText();
        if (text.isEmpty()) this.hasSelection = false;
        return text;
    }

    public boolean selectWord(int rawX, int rawY)
    {
        int[] at = this.chatPosition(rawX, rawY, false);
        if (at == null) return false;
        String text = this.drawnChatLines.get(at[0]).getChatComponent().getFormattedText();
        String plain = net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(text);
        if (plain == null || plain.isEmpty()) return false;
        int from = at[1], to = at[1];
        while (from > 0 && !Character.isWhitespace(text.charAt(from - 1))) from--;
        while (to < text.length() && !Character.isWhitespace(text.charAt(to))) to++;
        while (from < to && text.charAt(from) == '\u00a7') from += 2;
        if (from >= to) return false;
        this.anchorLine = this.focusLine = at[0];
        this.anchorChar = from;
        this.focusChar = to;
        this.selecting = false;
        this.hasSelection = true;
        return true;
    }

    public boolean isSelecting()
    {
        return this.selecting;
    }

    public boolean hasSelection()
    {
        return this.hasSelection && !this.getSelectedText().isEmpty();
    }

    public void clearSelection()
    {
        this.selecting = false;
        this.hasSelection = false;
    }

    public String getSelectedText()
    {
        if (!this.hasSelection) return "";
        boolean anchorFirst = this.before(this.anchorLine, this.anchorChar, this.focusLine, this.focusChar);
        int startLine = anchorFirst ? this.anchorLine : this.focusLine;
        int endLine = anchorFirst ? this.focusLine : this.anchorLine;
        StringBuilder out = new StringBuilder();
        Integer lastMessage = null;
        for (int line = Math.min(startLine, this.drawnChatLines.size() - 1); line >= Math.max(0, endLine); line--)
        {
            ChatLine chatLine = this.drawnChatLines.get(line);
            String text = chatLine.getChatComponent().getFormattedText();
            int[] range = this.selectedRange(line, text);
            Integer message = this.messageOf.get(chatLine);
            if (lastMessage != null) out.append(message != null && message.equals(lastMessage) ? " " : "\n");
            lastMessage = message;
            if (range == null) continue;
            String piece = net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(text.substring(range[0], range[1]));
            if (piece != null) out.append(piece);
        }
        return out.toString().replaceAll(" +\n", "\n").trim();
    }

    public String messageAt(int rawX, int rawY)
    {
        int[] at = this.chatPosition(rawX, rawY, false);
        if (at == null) return null;
        Integer message = this.messageOf.get(this.drawnChatLines.get(at[0]));
        StringBuilder out = new StringBuilder();
        for (int line = this.drawnChatLines.size() - 1; line >= 0; line--)
        {
            ChatLine chatLine = this.drawnChatLines.get(line);
            boolean same = message != null ? message.equals(this.messageOf.get(chatLine)) : line == at[0];
            if (!same) continue;
            String plain = net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(chatLine.getChatComponent().getFormattedText());
            if (plain == null) continue;
            if (out.length() > 0) out.append(' ');
            out.append(plain.trim());
        }
        return out.toString().trim();
    }

    public boolean getChatOpen()
    {
        return this.mc.currentScreen instanceof GuiChat;
    }

    public void deleteChatLine(int id)
    {
        Iterator<ChatLine> iterator = this.drawnChatLines.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline = iterator.next();

            if (chatline.getChatLineID() == id)
            {
                iterator.remove();
            }
        }

        iterator = this.chatLines.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline1 = iterator.next();

            if (chatline1.getChatLineID() == id)
            {
                iterator.remove();
                break;
            }
        }
    }

    public int getChatWidth()
    {
        return calculateChatboxWidth(this.mc.gameSettings.chatWidth);
    }

    public int getChatHeight()
    {
        return calculateChatboxHeight(this.getChatOpen() ? this.mc.gameSettings.chatHeightFocused : this.mc.gameSettings.chatHeightUnfocused);
    }

    public float getChatScale()
    {
        return this.mc.gameSettings.chatScale;
    }

    public static int calculateChatboxWidth(float scale)
    {
        int i = 320;
        int j = 40;
        return MathHelper.floor_float(scale * (float)(i - j) + (float)j);
    }

    public static int calculateChatboxHeight(float scale)
    {
        int i = 180;
        int j = 20;
        return MathHelper.floor_float(scale * (float)(i - j) + (float)j);
    }

    public int getLineCount()
    {
        return this.getChatHeight() / 9;
    }
}
