package com.voidscope;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class VoidScopeClient implements ClientModInitializer {
    public static VSConfig CONFIG;
    public static ChunkScanner SCANNER;
    public static EspRenderer ESP;
    public static Freecam FREECAM;
    public static OreSim ORE;
    public static boolean openGuiNextTick = false;

    private static KeyBinding guiKey, toggleKey, freecamKey;

    @Override
    public void onInitializeClient() {
        CONFIG = VSConfig.load();
        SCANNER = new ChunkScanner();
        ESP = new EspRenderer();
        FREECAM = new Freecam();
        ORE = new OreSim();

        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("voidscope", "main"));
        guiKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.voidscope.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, cat));
        toggleKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.voidscope.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, cat));
        freecamKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.voidscope.freecam", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, cat));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> VSCommands.register(dispatcher));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> FREECAM.onStartTick(mc));
        ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("voidscope", "hud"),
                (context, tickCounter) -> {
                    FREECAM.syncLook(MinecraftClient.getInstance());
                    ESP.render(context, tickCounter.getTickProgress(false));
                });
    }

    private void onEndTick(MinecraftClient mc) {
        while (toggleKey.wasPressed()) {
            CONFIG.enabled = !CONFIG.enabled;
            CONFIG.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal("§5[§dVoidScope§5] §r" + (CONFIG.enabled ? "§aBẬT" : "§cTẮT")), false);
        }
        while (freecamKey.wasPressed()) {
            if (mc.player != null && mc.currentScreen == null && CONFIG.enabled) FREECAM.toggle(mc);
        }
        while (guiKey.wasPressed()) {
            if (mc.player != null && mc.currentScreen == null) mc.setScreen(new VoidScopeScreen(null));
        }
        if (openGuiNextTick) {
            openGuiNextTick = false;
            if (mc.player != null) mc.setScreen(new VoidScopeScreen(null));
        }
        if (!CONFIG.enabled && FREECAM.isActive()) FREECAM.disable(mc);
        SCANNER.tick(mc, CONFIG);
        ORE.tick(mc, CONFIG);
        FREECAM.onEndTick(mc, CONFIG);
    }
}
