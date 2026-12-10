package dev.slayer.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.gui.ClickGuiScreen;
import dev.slayer.client.hud.SlayerHud;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.module.Module;
import dev.slayer.client.module.Modules;
import dev.slayer.client.tools.Selection;
import dev.slayer.client.tools.Waypoints;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import dev.slayer.client.schematic.SchematicManager;
import net.minecraft.client.gui.screens.TitleScreen;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.InteractionResult;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SlayerClient implements ClientModInitializer {
	/** The Reliable Client Discord server. */
	public static final String DISCORD = "https://discord.gg/uncAGfTA";

	public static void openDiscord(net.minecraft.client.gui.screens.Screen from) {
		net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(from, java.net.URI.create(DISCORD));
	}

	public static final String MOD_ID = "slayerclient";
	public static final String NAME = "Reliable Client";
	public static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance()
			.getModContainer(MOD_ID).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("1.0");
	public static final Logger LOGGER = LoggerFactory.getLogger(NAME);

	public static KeyMapping menuKey;
	public static KeyMapping zoomKey;
	public static KeyMapping elytraFaster;
	public static KeyMapping elytraSlower;
	public static KeyMapping minimapZoomIn, minimapZoomOut;
	/** Nudge Preview: forward, back, left, right, up, down. */
	public static final KeyMapping[] nudgeKeys = new KeyMapping[6];

	private static boolean wasInWorld;
	/** Set when the server we joined says it runs Reliable Client. */
	public static boolean serverHasMod;

	/** Server panels work in singleplayer, or on servers that run Reliable Client. */
	/** True when you're an operator (op) on the server you're on - e.g. your own Aternos server. */
	public static boolean isOperator() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
	}

	public static boolean serverFeaturesAllowed() {
		Minecraft mc = Minecraft.getInstance();
		return mc.hasSingleplayerServer() || serverHasMod;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(id("main"));

		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, category));
		zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.zoom", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, category));

		minimapZoomIn = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.minimap_zoom_in", InputConstants.Type.KEYBOARD, 61, category));
		minimapZoomOut = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.minimap_zoom_out", InputConstants.Type.KEYBOARD, 45, category));
		elytraFaster = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.elytra_faster", InputConstants.Type.KEYBOARD, InputConstants.KEY_UP, category));
		elytraSlower = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.slayerclient.elytra_slower", InputConstants.Type.KEYBOARD, InputConstants.KEY_DOWN, category));

		int[] nudgeDefaults = {InputConstants.KEY_NUMPAD8, InputConstants.KEY_NUMPAD2, InputConstants.KEY_NUMPAD4,
				InputConstants.KEY_NUMPAD6, InputConstants.KEY_NUMPAD9, InputConstants.KEY_NUMPAD3};
		String[] nudgeNames = {"forward", "back", "left", "right", "up", "down"};
		for (int i = 0; i < 6; i++) {
			nudgeKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
					"key.slayerclient.nudge_" + nudgeNames[i], InputConstants.Type.KEYBOARD, nudgeDefaults[i], category));
		}

		// Every module gets an (unbound) key in Options > Controls > Reliable Client
		for (Module m : Modules.ALL) {
			m.toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
					"key.slayerclient.toggle." + m.id, InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
		}

		ClientPlayNetworking.registerGlobalReceiver(ServerFeatures.Hello.TYPE, (payload, context) -> serverHasMod = true);
		ClientPlayNetworking.registerGlobalReceiver(ServerFeatures.JobDone.TYPE, (payload, context) -> Modules.onJobDone(payload.kind(), payload.count()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> serverHasMod = false);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> dev.slayer.client.gui.MultiplayerStyle.onJoin(mc));

		Config.load();
		Waypoints.load();

		// hide the "Teleported ..." / "Successfully filled ..." replies to commands the client sends itself
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register(
				(message, overlay) -> overlay || !(dev.slayer.client.module.PlayerAi.capture(message.getString())
						|| dev.slayer.client.gui.PlayerInventoryScreen.capture(message.getString())
						|| dev.slayer.client.gui.GameRulesScreen.capture(message.getString())
						|| dev.slayer.client.module.OpCommands.hideFeedback(message.getString())));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player != null) {
				dev.slayer.client.module.OpCommands.tick();
				dev.slayer.client.tools.PortableCrafting.tick(mc);
				dev.slayer.client.module.OpCommands.showProgress(mc);
			}
			else dev.slayer.client.module.OpCommands.clear();
			while (menuKey.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new ClickGuiScreen());
			}

			boolean inWorld = mc.player != null;
			if (!inWorld && wasInWorld) {
				// left the world: server-side toggles are gone, reset them without sending commands
				for (Module m : Modules.ALL) if (!m.isPersistent()) m.setEnabledSilently(false);
			}
			wasInWorld = inWorld;

			Modules.AUTO_RECONNECT.track(mc);
			Modules.AUTO_RECONNECT.tickScreen(mc);
			SchematicManager.tick();
			if (!wasInWorld) { /* nothing */ }
			if (!Modules.NUDGE.isEnabled()) for (KeyMapping k : nudgeKeys) while (k.consumeClick()) { }
			Modules.tick(mc);
			if (mc.player != null) Selection.render();
			if (!Modules.ELYTRA_FLIGHT.isEnabled() && !Modules.FLY.isEnabled()) {
				while (elytraFaster.consumeClick()) { }
				while (elytraSlower.consumeClick()) { }
			}
		});

		// Reliable Purple Gear texture pack comes with the client and is on by default
		// (you can still switch it off in Options > Resource Packs)
		net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("slayerclient").ifPresent(mod ->
				net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(id("purple_gear"), mod,
						Component.literal("\u00a75Reliable Purple Gear"),
						net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.DEFAULT_ENABLED));

		dev.slayer.client.hud.HudLayout.load();
		dev.slayer.client.tools.ChestSort.init();
		dev.slayer.client.tools.PortableCrafting.init();
		net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents.AFTER.register(
				(level, player, pos, state) -> dev.slayer.client.module.AdminTools.afterBreak(Minecraft.getInstance(), pos, state));
		HudElementRegistry.addLast(id("hud"), SlayerHud::extract);

		// Open the menu from the title screen and the pause (Esc) menu:
		// a purple "Reliable Client" button + Right Shift works there too.
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof DisconnectedScreen ds) {
				Modules.AUTO_RECONNECT.onDisconnectScreen(ds, Screens.getWidgets(screen));
				return;
			}
			if (screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen jm) {
				dev.slayer.client.gui.MultiplayerStyle.style(mc, jm, w, h);
				return;
			}
			// every other menu before you're in a world gets the same purple & black look
			if (dev.slayer.client.gui.MultiplayerStyle.isMenu(mc, screen)) dev.slayer.client.gui.MultiplayerStyle.styleMenu(mc, screen, !(screen instanceof TitleScreen));
			dev.slayer.client.gui.MultiplayerStyle.onTitleScreen(mc, screen);
			if (!(screen instanceof TitleScreen) && !(screen instanceof PauseScreen)) return;
			Screens.getWidgets(screen).add(Button.builder(Component.literal("\u00a75\u2726 \u00a7dReliable Client"),
					b -> mc.gui.setScreen(new ClickGuiScreen(screen))).bounds(4, 4, 98, 20).build());
			Screens.getWidgets(screen).add(Button.builder(Component.literal("\u00a7d\u2709 Update Log"),
					b -> mc.gui.setScreen(new dev.slayer.client.gui.UpdateLogScreen(screen))).bounds(106, 4, 80, 20).build());
			Screens.getWidgets(screen).add(Button.builder(Component.literal("\u00a79\u25cf \u00a7fDiscord"),
					b -> openDiscord(screen)).bounds(190, 4, 64, 20).build());
			ScreenKeyboardEvents.afterKeyPress(screen).register((s, key) -> {
				if (menuKey.matches(key)) mc.gui.setScreen(new ClickGuiScreen(s));
			});
		});

		// Excavator picks its corners from left-clicks (and doesn't break the clicked block)
		// Rope: right-click a boat / minecart with a lead
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				level.isClientSide() && Modules.ROPE.onUse(player, hand, entity) ? InteractionResult.FAIL : InteractionResult.PASS);

		// Infection: notice when you place the seed block (the click still places it normally)
		// World Edit wand: right-click = corner 2 (the click does nothing else)
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide()) return InteractionResult.PASS;
			if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && Modules.GOD_EDIT.onRightClick(player, hit.getBlockPos())) return InteractionResult.FAIL;
			Modules.INFECTION.onPlace(player, hand, hit);
			return InteractionResult.PASS;
		});

		// World Edit: //set, //replace ... typed in chat
		net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register(
				(dispatcher, buildContext) -> dev.slayer.client.module.GodEdit.registerCommands(dispatcher, buildContext));

		AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) -> {
			if (level.isClientSide() && Modules.GOD_EDIT.onLeftClick(player, pos)) return InteractionResult.FAIL;
			if (level.isClientSide() && Modules.EXCAVATOR.onBlockClicked(pos)) return InteractionResult.FAIL;
			return InteractionResult.PASS;
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Config.save());

		LOGGER.info("{} {} loaded - press Right Shift for the menu", NAME, VERSION);
	}

	/** Short messages become a toast, long ones go to chat. */
	public static void chat(String msg) {
		Minecraft mc = Minecraft.getInstance();
		String plain = msg.replaceAll("\u00a7.", "");
		if (plain.length() <= 70) {
			Toasts.show(msg, "", msg.startsWith("\u00a7c") ? Toasts.Kind.WARN : Toasts.Kind.INFO);
			return;
		}
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("\u00a75[\u00a7dReliable\u00a75] \u00a7f" + msg));
		}
	}

	public static void toast(String title, String text, Toasts.Kind kind) {
		Toasts.show(title, text, kind);
	}

	/** Sends a command (without the slash). Returns false if not in a world. */
	public static boolean sendCommand(String command) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) return false;
		mc.getConnection().sendCommand(command);
		return true;
	}
}
