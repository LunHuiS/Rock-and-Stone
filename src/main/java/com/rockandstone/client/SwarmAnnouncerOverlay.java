package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Draws the swarm announcement as an announcer card: the portrait on the left, the typewriter line on
 * its right, both centred on the same horizontal line.
 * <p>
 * The overlay is registered above every vanilla overlay, so the announcement stays readable on top of
 * the hotbar, the chat and the boss bars. The line sits a little above the vanilla action bar slot.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SwarmAnnouncerOverlay implements IGuiOverlay
{
    private static final ResourceLocation PORTRAIT =
            ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "textures/gui/announcer.png");

    /** Side length of the portrait, the image is drawn one to one so it stays pixel sharp. */
    private static final int PORTRAIT_SIZE = 32;

    /** Space between the portrait and the first letter. */
    private static final int GAP = 6;

    /** Distance of the card centre from the bottom of the screen, slightly above the action bar. */
    private static final int BOTTOM_OFFSET = 72;

    private static final int TEXT_COLOR = 0xFFFFFF;

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event)
    {
        event.registerAboveAll("swarm_announcer", new SwarmAnnouncerOverlay());
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height)
    {
        String text = ClientSwarmMessages.visibleText();
        Minecraft minecraft = Minecraft.getInstance();
        if (text.isEmpty() || minecraft.player == null || minecraft.options.hideGui)
        {
            return;
        }

        Font font = minecraft.font;
        int total = PORTRAIT_SIZE + GAP + font.width(text);
        int left = (width - total) / 2;
        int centerY = height - BOTTOM_OFFSET;
        int top = centerY - PORTRAIT_SIZE / 2;

        graphics.blit(PORTRAIT, left, top, PORTRAIT_SIZE, PORTRAIT_SIZE, 0.0F, 0.0F,
                PORTRAIT_SIZE, PORTRAIT_SIZE, PORTRAIT_SIZE, PORTRAIT_SIZE);
        graphics.drawString(font, text, left + PORTRAIT_SIZE + GAP,
                centerY - font.lineHeight / 2, TEXT_COLOR, true);
    }
}
