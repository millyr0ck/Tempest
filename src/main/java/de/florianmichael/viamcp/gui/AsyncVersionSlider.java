/*
 * This file is part of ViaMCP - https://github.com/FlorianMichael/ViaMCP
 * Copyright (C) 2020-2024 FlorianMichael/EnZaXD <florian.michael07@gmail.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package de.florianmichael.viamcp.gui;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.utils.render.Glyphs;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.MathHelper;

import java.awt.Color;
import java.util.Collections;
import java.util.List;

public class AsyncVersionSlider extends GuiButton {
    private float dragValue = (float) 0;

    private final List<ProtocolVersion> values;
    private float sliderValue;
    public boolean dragging;

    public AsyncVersionSlider(int buttonId, int x, int y , int widthIn, int heightIn)
    {
        super(buttonId, x, y, Math.max(widthIn, 110), heightIn, "");
        this.values = ViaLoadingBase.PROTOCOLS;
        Collections.reverse(values);
        this.sliderValue = dragValue;
        this.displayString = values.get((int) Math.ceil(this.sliderValue * (values.size() - 1))).getName();
    }

    public void drawButton(Minecraft mc, int mouseX, int mouseY)
    {
        if (!this.visible)
        {
            return;
        }

        this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
        this.mouseDragged(mc, mouseX, mouseY);

        boolean active = this.hovered || this.dragging;
        Color ACCENT = rip.tempest.interfaces.menu.MenuTheme.accent();
        float handleX = this.xPosition + 4 + this.sliderValue * (this.width - 8);
        float filled = handleX - this.xPosition;

        if (rip.tempest.interfaces.menu.MenuTheme.astolfo())
        {
            Glyphs.bar(this.xPosition, this.yPosition, this.width, this.height, active ? new Color(20, 20, 20, 0x99) : new Color(18, 18, 18, 0x88));
            Glyphs.bar(this.xPosition, this.yPosition, filled, this.height, new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 40));
            rip.tempest.interfaces.menu.MenuTheme.frame(this.xPosition, this.yPosition, this.width, this.height,
                    active ? ACCENT : new Color(51, 51, 51, 128));
            Glyphs.bar(handleX - 1.0F, this.yPosition + 1.0F, 2.0F, this.height - 2.0F, ACCENT);
            mc.fontRendererObj.drawString(this.displayString, this.xPosition + (this.width - mc.fontRendererObj.getStringWidth(this.displayString)) / 2.0F,
                    this.yPosition + (this.height - 8) / 2.0F, active ? ACCENT.getRGB() : 0xFFE0E0E0, false);
            return;
        }

        Glyphs.bar(this.xPosition, this.yPosition, this.width, this.height, new Color(255, 255, 255, active ? 18 : 9));
        rip.tempest.interfaces.menu.MenuTheme.hairline(this.xPosition, this.yPosition + this.height - 0.5F, this.width, 1.0F);
        rip.tempest.interfaces.menu.MenuTheme.sliderFill(this.xPosition, this.yPosition, this.width, this.height, this.sliderValue, active ? 1.0F : 0.0F);

        CustomFontRenderer font = rip.tempest.interfaces.menu.MenuTheme.bold();
        font.drawCenteredString(this.displayString, this.xPosition + this.width / 2.0F, this.yPosition + (this.height - font.getHeight()) / 2.0F, 0xFFE6E6EE);
    }

    protected int getHoverState(boolean mouseOver)
    {
        return 0;
    }

    protected void mouseDragged(Minecraft mc, int mouseX, int mouseY)
    {
        if (this.visible)
        {
            if (this.dragging)
            {
                this.sliderValue = (float)(mouseX - (this.xPosition + 4)) / (float)(this.width - 8);
                this.sliderValue = MathHelper.clamp_float(this.sliderValue, 0.0F, 1.0F);
                this.dragValue = sliderValue;

                int selectedProtocolIndex = (int) Math.ceil(this.sliderValue * (values.size() - 1));
                this.displayString = values.get(selectedProtocolIndex).getName();
                ViaLoadingBase.getInstance().reload(values.get(selectedProtocolIndex));
            }

        }
    }

    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY)
    {
        if (super.mousePressed(mc, mouseX, mouseY))
        {
            this.sliderValue = (float)(mouseX - (this.xPosition + 4)) / (float)(this.width - 8);
            this.sliderValue = MathHelper.clamp_float(this.sliderValue, 0.0F, 1.0F);
            this.dragValue = sliderValue;

            int selectedProtocolIndex = (int) Math.ceil(this.sliderValue * (values.size() - 1));
            this.displayString = values.get(selectedProtocolIndex).getName();
            ViaLoadingBase.getInstance().reload(values.get(selectedProtocolIndex));
            this.dragging = true;
            return true;
        }
        else
        {
            return false;
        }
    }

    public void mouseReleased(int mouseX, int mouseY)
    {
        this.dragging = false;
    }

    public void setVersion(int protocol)
    {
        this.dragValue = (float) ViaLoadingBase.PROTOCOLS.indexOf(ProtocolVersion.getProtocol(protocol)) / (ViaLoadingBase.PROTOCOLS.size() - 1);
        this.sliderValue = this.dragValue;

        int selectedProtocolIndex = (int) Math.ceil(this.sliderValue * (values.size() - 1));
        this.displayString = values.get(selectedProtocolIndex).getName();
    }
}
