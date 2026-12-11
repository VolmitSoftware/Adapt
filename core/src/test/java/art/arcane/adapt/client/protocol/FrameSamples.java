package art.arcane.adapt.client.protocol;

import art.arcane.adapt.testkit.TestBuilds;
import art.arcane.adapt.engine.notification.HudSlot;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.api.insight.InsightBond;
import art.arcane.adapt.api.insight.InsightKind;
import art.arcane.adapt.client.view.KeptView;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationEntry;
import art.arcane.adapt.client.view.MutationSide;
import art.arcane.adapt.client.view.MutationSpreadView;
import art.arcane.adapt.client.view.MutationWords;
import art.arcane.adapt.client.view.SpendView;
import art.arcane.adapt.client.view.GroupLabelView;
import art.arcane.adapt.client.view.ShortNameView;
import art.arcane.adapt.client.view.XpGuideView;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerDelta;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceGroupView;
import art.arcane.adapt.client.view.PreferenceKey;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.RequirementView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.client.view.ToolView;
import art.arcane.adapt.platform.menu.ClickKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One fixed example of every frame, keyed by the golden file name it encodes to. */
final class FrameSamples {
  static final IconRef ICON = new IconRef("minecraft:feather", 7, "adapt:skill/agility", "adapt:gui/agility");
  static final IconRef PLAIN_ICON = IconRef.item("minecraft:paper");

  private FrameSamples() {
  }

  static Map<String, ServerFrame> server() {
    Map<String, ServerFrame> frames = new LinkedHashMap<>();
    frames.put("server-accept", new ServerFrame.Accept(ClientProtocol.VERSION, new ServerInfo(ServerTier.MODDED, new BuildStamp("3.0.0", "1a2b3c", "fabric", "26.3", Map.of("adapt", "d4e5")), ClientProtocol.ALL)));
    frames.put("server-catalog", new ServerFrame.Catalog(catalog()));
    frames.put("server-player", new ServerFrame.Player(player()));
    frames.put("server-player-update", new ServerFrame.PlayerUpdate(new PlayerDelta(
        new PlayerHeader(13, 0.25D, 5, 13, 2L),
        List.of(new SkillLineView("agility", 150D, 4, 0.5D, 25D, 3L, MasterworkState.MASTERWORKED)),
        Map.of("adapt:agility/wall_jump", 0),
        List.of(new PreferenceValue(new PreferenceKey(PreferenceOwner.SKILL, "agility", "enabled"), "OFF")),
        List.of(new PreferenceKey(PreferenceOwner.ADAPTATION, "adapt:agility/wall_jump", "enabled")),
        new PlayerAccess(false, false, true, List.of("agility"), Map.of("agility", List.of(List.of("adapt:agility/wall_jump")))),
        List.of("adapt:agility/leaps"), null
    )));
    frames.put("server-open-route", new ServerFrame.OpenRoute(new Route.Adaptation("adapt:agility/wall_jump")));
    frames.put("server-open-route-guide", new ServerFrame.OpenRoute(new Route.Guide("golemancy", "crook")));
    frames.put("server-open-route-mutate-leads", new ServerFrame.OpenRoute(new Route.MutateLeads()));
    frames.put("server-panel-open", new ServerFrame.PanelOpen(panel()));
    frames.put("server-panel-update", new ServerFrame.PanelUpdate(panel()));
    frames.put("server-panel-close", new ServerFrame.PanelClose(300));
    frames.put("server-panel-open-dressed", new ServerFrame.PanelOpen(panel().withDress(new PanelDress("adapt:discovery", Map.of(13, 0.5, 14, 1.0)))));
    frames.put("server-panel-update-dressed", new ServerFrame.PanelUpdate(panel().withDress(PanelDress.PLAIN)));
    frames.put("server-skin-open", new ServerFrame.SkinOpen(skin()));
    frames.put("server-skin-update", new ServerFrame.SkinUpdate(skin()));
    frames.put("server-hud-publish", new ServerFrame.HudPublish("adapt:xp", -5, 3000L,
        List.of(HudSlot.LEFT, HudSlot.RIGHT), "§b+12 Agility"));
    frames.put("server-hud-clear", new ServerFrame.HudClear("adapt:xp"));
    frames.put("server-hud-status", new ServerFrame.HudStatus("adapt:rift/blink", HudGlyph.CHARGES, "rift", ICON,
        "Blink", 1_700_000_000_000L, 8000L, 2, 5, false));
    frames.put("server-hud-clear-all", new ServerFrame.HudClearAll());
    frames.put("server-xp-earned", new ServerFrame.XpEarned("agility", 12.5D, 1012.5D, 9, 0.75D));
    frames.put("server-toast", new ServerFrame.Toast(ToastKind.LEVEL_UP, ICON, "Agility 10", "+1 knowledge", ""));
    frames.put("server-toast-challenge", new ServerFrame.Toast(ToastKind.CHALLENGE, ICON, "Marathon", "Run 50 km", ""));
    frames.put("server-toast-skill", new ServerFrame.Toast(ToastKind.SIGNATURE, ICON, "Called Shot", "Mark a target",
        "adapt:ranged+adapt:stealth"));
    frames.put("server-custom-items", new ServerFrame.CustomItems(List.of(
        new ItemDescriptor("adapt:bound_ender_pearl", "minecraft:ender_pearl", "Bound Pearl", List.of("Linked"),
            "adapt:bound_ender_pearl", 0, new byte[] {1, 2, 3, (byte) 0xFF}),
        new ItemDescriptor("adapt:experience_orb", "minecraft:paper", "Orb", List.of(), null, 42, new byte[0])
    )));
    frames.put("server-feedback", new ServerFrame.Feedback(FeedbackKind.FAILURE, "Not enough knowledge"));
    frames.put("server-insight-target", insight());
    frames.put("server-insight-vitals", new ServerFrame.InsightVitals(4242, 12.5D, 4D));
    frames.put("server-insight-marks", new ServerFrame.InsightMarks(List.of(
        new ServerFrame.InsightMarks.Mark(77, InsightKind.HOSTILE, 0.5D),
        new ServerFrame.InsightMarks.Mark(-3, InsightKind.PLAYER, 1D))));
    frames.put("server-insight-clear", new ServerFrame.InsightClear());
    frames.put("server-mutate-offers", new ServerFrame.MutateOffers(List.of("swords", "stealth")));
    frames.put("server-mutation-kept", new ServerFrame.MutationKept("Kept without learning",
        List.of(new KeptView("adapt:swords+adapt:stealth", "swords-machete", 1), new KeptView("adapt:swords+adapt:stealth", "stealth-sight", 2))));
    frames.put("server-mutation-tools", new ServerFrame.MutationTools(List.of(new ToolView("adapt:swords/upgrade/tempest_flow",
        "adapt:swords/tool/whetstone", "Whetstone", new IconRef("minecraft:flint", 4902919, null, "adapt:textures/gui/tool/tool-swords-whetstone.png"),
        2))));
    frames.put("server-mutation-spread", new ServerFrame.MutationSpread(spread()));
    frames.put("server-xp-guides", new ServerFrame.XpGuides("Earning XP", List.of(
        new XpGuideView("swords", List.of(), List.of(new XpGuideView.Section("swords", "Swords", List.of("Hit mobs with a sword", "Kill mobs with a sword")))),
        new XpGuideView("adapt:swords+adapt:stealth", List.of("swords", "stealth"), List.of(
            new XpGuideView.Section("swords", "Swords", List.of("Hit mobs with a sword")),
            new XpGuideView.Section("stealth", "Stealth", List.of("Sneak")),
            new XpGuideView.Section("", "Mutation", List.of("Both parents fill one bar")))))));
    frames.put("server-spending", new ServerFrame.Spending(true, List.of(
        new SpendView("adapt:swords+adapt:stealth", "adapt:swords/upgrade/witherblade", 2, 45, 1, SpendView.Source.LEARNED),
        new SpendView("adapt:swords+adapt:stealth", "swords-machete", 1, 0, 0, SpendView.Source.KEPT))));
    frames.put("server-group-labels", new ServerFrame.GroupLabels(List.of(
        new GroupLabelView("hunter", List.of("When Struck", "The Hunt")),
        new GroupLabelView("kinetics", List.of("Spear", "Mace", "Movement")))));
    frames.put("server-short-names", new ServerFrame.ShortNames(List.of(
        new ShortNameView("adapt:pickaxe/drop_to_inventory", "Drop to Inventory"),
        new ShortNameView("adapt:hunter/luck", "Luck"))));
    frames.put("server-adaptation-recipes", new ServerFrame.AdaptationRecipes(List.of(
        new RecipeView("adapt:brewing/haste", RecipeView.Kind.BREWING, 1, "minecraft:haste", 0, List.of(
            new RecipeView.Item(new IconRef("minecraft:potion", 0, null,
                "minecraft:textures/item/potion_overlay.png#33ebff|minecraft:textures/item/potion.png"), "",
                "item.minecraft.potion.effect.swiftness", 1, List.of(new RecipeView.Effect("minecraft:speed", 0, 3600, false))),
            new RecipeView.Item(IconRef.item("minecraft:amethyst_shard"), "", "", 1, List.of())),
            new RecipeView.Item(new IconRef("minecraft:potion", 0, null,
                "minecraft:textures/item/potion_overlay.png#ffff00|minecraft:textures/item/potion.png"), "Bottled Haste", "", 1,
                List.of(new RecipeView.Effect("minecraft:haste", 1, 600, false)))),
        new RecipeView("adapt:architect/chalk_line", RecipeView.Kind.SHAPED, 2, "minecraft:string", 2, List.of(
            new RecipeView.Item(IconRef.item("minecraft:string"), "", "", 1, List.of(),
                List.of(new RecipeView.Item(IconRef.item("minecraft:cobweb"), "", "", 1, List.of()))), RecipeView.Item.NONE, RecipeView.Item.NONE,
            new RecipeView.Item(IconRef.item("minecraft:stick"), "", "", 1, List.of())),
            new RecipeView.Item(new IconRef("minecraft:stick", 4902922, null, null), "Chalk Polyline Wand", "", 1, List.of())))));
    RecipeView.Item crook = new RecipeView.Item(new IconRef("minecraft:iron_hoe", 4902969, null, null), "Golem Crook", "", 1, List.of());
    frames.put("server-skill-guides", new ServerFrame.SkillGuides("Guide", List.of(new GuideView("adapt:golemancy", List.of(
        new GuideView.Entry("crook", "Items", crook, "Crook", "adapt:golemancy/animus_binding", 1, "Unlocks with Animus Binding I",
            List.of(new GuideView.Line("Right-click a golem to open its window."),
                new GuideView.Recipe(new RecipeView("adapt:golemancy/animus_binding", RecipeView.Kind.SHAPED, 1, "crook", 1, List.of(
                    new RecipeView.Item(IconRef.item("minecraft:iron_ingot"), "", "", 1, List.of()),
                    new RecipeView.Item(IconRef.item("minecraft:stick"), "", "", 1, List.of())), crook)),
                new GuideView.Step(1, "Place four iron blocks in a T.", List.of(
                    new RecipeView.Item(IconRef.item("minecraft:iron_block"), "", "", 4, List.of())), RecipeView.Item.NONE),
                new GuideView.Row("Fits", List.of(new RecipeView.Item(IconRef.item("minecraft:iron_block"), "Iron", "", 1, List.of()))))),
        new GuideView.Entry("unlocks", "Progress", crook, "What unlocks what", "", 0, "", List.of()))))));
    frames.put("server-asset-manifest", new ServerFrame.AssetManifest(List.of(
        new AssetRef("adapt:textures/gui/skill/agility.png", "da39a3ee5e6b4b0d3255bfef95601890afd80709"),
        new AssetRef("alchemist:themes/alchemy.json", "0123456789abcdef0123456789abcdef01234567"))));
    frames.put("server-asset", new ServerFrame.Asset("alchemist:textures/gui/skill/alchemy.png",
        "0123456789abcdef0123456789abcdef01234567", new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47}));
    return frames;
  }

  /**
   * The frames whose form changed since {@link ClientProtocol#MIN_VERSION}, as a session of that version reads them:
   * keyed by their golden file, without masterwork state or masterwork groups.
   */
  static Map<String, ServerFrame> minVersion() {
    Map<String, ServerFrame> server = server();
    CatalogView catalog = ((ServerFrame.Catalog) server.get("server-catalog")).catalog();
    PlayerView player = ((ServerFrame.Player) server.get("server-player")).player();
    PlayerDelta delta = ((ServerFrame.PlayerUpdate) server.get("server-player-update")).delta();
    Map<String, ServerFrame> frames = new LinkedHashMap<>();
    frames.put("server-catalog-v8", new ServerFrame.Catalog(new CatalogView(catalog.revision(), catalog.locale(),
        catalog.skills().stream().map((SkillView skill) -> new SkillView(skill.id(), skill.name(), skill.description(),
            skill.icon(), skill.color(), skill.enabled(), skill.rowGroups(), skill.preferences(), skill.adaptations())).toList(),
        catalog.preferences(), MasterworkView.NONE)));
    frames.put("server-player-v8", new ServerFrame.Player(new PlayerView(player.header(), hidden(player.skills()),
        player.adaptationLevels(), player.preferences(), player.access())));
    frames.put("server-skin-open-v8", new ServerFrame.SkinOpen(skin(MenuSkin.builder("golemancy:golem", "golemancy"))));
    frames.put("server-skin-update-v8", new ServerFrame.SkinUpdate(skin(MenuSkin.builder("golemancy:golem", "golemancy"))));
    frames.put("server-player-update-v8", new ServerFrame.PlayerUpdate(new PlayerDelta(delta.header(), hidden(delta.skills()),
        delta.adaptationLevels(), delta.preferences(), delta.clearedPreferences(), delta.access())));
    return frames;
  }

  private static List<SkillLineView> hidden(List<SkillLineView> lines) {
    return lines.stream().map((SkillLineView line) -> new SkillLineView(line.skillId(), line.xp(), line.level(),
        line.progress(), line.xpToNext(), line.knowledge(), MasterworkState.HIDDEN)).toList();
  }

  static Map<String, ClientFrame> client() {
    Map<String, ClientFrame> frames = new LinkedHashMap<>();
    frames.put("client-hello", new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.ALL, new BuildStamp("3.0.0", "1a2b3c", "fabric", "26.3", Map.of("adapt", "d4e5", "example", "f6"))));
    frames.put("client-hello-withdraw", new ClientFrame.Hello(0, 0, TestBuilds.CLIENT));
    frames.put("client-learn", new ClientFrame.Learn("adapt:agility/wall_jump", 3, 42L));
    frames.put("client-unlearn", new ClientFrame.Unlearn("adapt:agility/wall_jump", 1, 42L));
    frames.put("client-set-preference", new ClientFrame.SetPreference(PreferenceOwner.ADAPTATION, "adapt:rift/blink",
        "momentum", "STOP"));
    frames.put("client-reset-preference", new ClientFrame.ResetPreference(PreferenceOwner.SKILL, "agility"));
    frames.put("client-set-player-preference", new ClientFrame.SetPreference(PreferenceOwner.PLAYER, "",
        "aesthetic-effects", "OFF"));
    frames.put("client-open", new ClientFrame.Open(new Route.Skill("agility")));
    frames.put("client-open-skills", new ClientFrame.Open(new Route.Skills()));
    frames.put("client-panel-click", new ClientFrame.PanelClick(300, 4, 13, ClickKind.SHIFT_RIGHT));
    frames.put("client-panel-input", new ClientFrame.PanelInput(300, 4, 22, "über 64"));
    frames.put("client-panel-closed", new ClientFrame.PanelClosed(300));
    frames.put("client-skin-input", new ClientFrame.SkinInput(301, 3, "logs"));
    frames.put("client-jump-key", new ClientFrame.JumpKey(true));
    frames.put("client-mutate", new ClientFrame.Mutate("swords"));
    frames.put("client-mutation-request", new ClientFrame.MutationRequest("swords", "stealth", true));
    frames.put("client-open-mutate", new ClientFrame.Open(new Route.Mutate("swords")));
    frames.put("client-unmutate", new ClientFrame.Unmutate("swords"));
    frames.put("client-open-masterwork", new ClientFrame.Open(new Route.Masterwork("swords")));
    frames.put("client-unmasterwork", new ClientFrame.Unmasterwork("swords"));
    frames.put("client-buy-mastery", new ClientFrame.BuyMastery("swords", "adapt:swords/bladedance"));
    frames.put("client-open-mastery", new ClientFrame.OpenMastery("discovery", "adapt:discovery/scholar"));
    frames.put("client-masterwork", new ClientFrame.Masterwork("agility"));
    frames.put("client-asset-request", new ClientFrame.AssetRequest(List.of("alchemist:textures/gui/skill/alchemy.png",
        "alchemist:themes/alchemy.json")));
    return frames;
  }

  static MutationSpreadView spread() {
    MutationEntry upgrade = new MutationEntry("adapt:swords/upgrade/witherblade", ICON, "Witherblade", "Wither on hit.\n13 / 13 / 16 knowledge", 0);
    MutationEntry kept = new MutationEntry("swords-machete", ICON, "Machete I", "Cut through foliage.", 1);
    MutationEntry tool = new MutationEntry("ledger", IconRef.item("minecraft:book"), "Ledger", "Tool", 0);
    MutationEntry lost = new MutationEntry("stealth-sight", ICON, "Ghost Sight II", "", 2);
    MutationSide lead = new MutationSide("swords", 22, List.of(upgrade), List.of(kept), List.of(tool), List.of(lost),
        "5 Swords levels · 9 Swords knowledge");
    return new MutationSpreadView("swords", "stealth", "Silent Duelist", "Level 17 · 37 knowledge", List.of(upgrade), lead,
        MutationSide.NONE, List.of(new MutationCandidate("stealth", 17, MutationCandidate.State.ELIGIBLE, ""),
        new MutationCandidate("axes", 9, MutationCandidate.State.LEVEL_TOO_LOW, "Needs level 15")),
        new MutationWords("Mutate", "Lead", "Partner", "Gains", "Loses", "Hold to mutate", "This cannot be undone", "Swap lead",
            "Level {level}"),
        "adapt:swords+adapt:stealth");
  }

  static ServerFrame.InsightTarget insight() {
    return new ServerFrame.InsightTarget(4242, "minecraft:wolf", "Rex", InsightKind.PASSIVE, 16D, 20D, 0D, 4D,
        InsightBond.OWNED, "Steve", List.of("adapt:stable_hand"),
        List.of(new ServerFrame.InsightTarget.Stat("minecraft:attack_damage", 4D),
            new ServerFrame.InsightTarget.Stat("minecraft:movement_speed", 0.3D)),
        List.of(new ServerFrame.InsightTarget.Effect("minecraft:speed", 1, 600, false),
            new ServerFrame.InsightTarget.Effect("minecraft:poison", 0, -1, true)));
  }

  static CatalogView catalog() {
    PreferenceView enabled = new PreferenceView("enabled", "Enabled", "ON", List.of(
        new PreferenceChoiceView("ON", "On", IconRef.item("minecraft:lime_dye"), 1),
        new PreferenceChoiceView("OFF", "Off", IconRef.item("minecraft:gray_dye"), 1)
    ), true);
    AdaptationView wallJump = new AdaptationView(
        "adapt:agility/wall_jump",
        "agility",
        "Wall Jump",
        "Jump off walls.",
        "Sneak against a wall in the air",
        ICON,
        true,
        2,
        false,
        List.of(5, 7),
        List.of(5, 7),
        List.of(1, 1),
        List.of(new RequirementView("adapt:agility/super_jump", 1)),
        List.of(List.of("+1 jump"), List.of("+2 jumps", "Less fall damage")),
        List.of(enabled),
        List.of(new PreferenceGroupView("effects", "Effects", PLAIN_ICON,
            List.of(new PreferenceGroupView.Entry("enabled", PLAIN_ICON))))
    );
    SkillView agility = new SkillView(
        "agility",
        "Agility",
        "Move faster.",
        ICON,
        0x55FFFF,
        true,
        List.of(List.of("adapt:agility/wall_jump")),
        List.of(enabled),
        List.of(wallJump),
        List.of(new MasteryView("adapt:agility/leaps", "Leaps", ICON, List.of("adapt:agility/wall_jump"), "Soft landings", "Choose skills"))
    );
    PreferenceView aesthetic = new PreferenceView("aesthetic-effects", "Aesthetic effects", "ON", List.of(
        new PreferenceChoiceView("ON", "On", IconRef.item("minecraft:lime_stained_glass_pane"), 1),
        new PreferenceChoiceView("OFF", "Off", IconRef.item("minecraft:red_stained_glass_pane"), 1)
    ), false);
    return new CatalogView(42L, "en_US", List.of(agility), List.of(aesthetic), new MasterworkView(25, 1, 20, 30,
        List.of(new MasterworkView.Entry("agility", "Windrunner", "Sprinting never tires you",
            List.of(new MasterworkView.Gain("wall_jump", "One more jump", true, List.of(List.of("+3 jumps")))), "Sprinting also heals"))));
  }

  static PlayerView player() {
    return new PlayerView(
        new PlayerHeader(12, 0.5D, 3, 12, 1L),
        List.of(new SkillLineView("agility", 100D, 3, 0.25D, 50D, 2L, MasterworkState.AVAILABLE)),
        Map.of("adapt:agility/wall_jump", 2, "adapt:agility/super_jump", 1),
        List.of(
            new PreferenceValue(new PreferenceKey(PreferenceOwner.SKILL, "agility", "enabled"), "ON"),
            new PreferenceValue(new PreferenceKey(PreferenceOwner.ADAPTATION, "adapt:agility/wall_jump", "enabled"), "ON"),
            new PreferenceValue(new PreferenceKey(PreferenceOwner.PLAYER, "", "aesthetic-effects"), "OFF")
        ),
        new PlayerAccess(true, true, false, List.of("agility"),
            Map.of("agility", List.of(List.of("adapt:agility/wall_jump"), List.of("adapt:agility/super_jump")), "rift", List.of())),
        List.of("adapt:agility/leaps"), List.of("agility")
    );
  }

  static PanelView panel() {
    return new PanelView(300, 4, "Settings", 3, PanelLayout.FORM, new PanelPaging(1, 3, 40), List.of("Adapt", "Core"),
        List.of(
            new PanelTile(13, ICON, 1, "Sounds", List.of("Plays sounds", ""), true, TileHint.of(HintKind.TOGGLE, "ON"),
                TileRole.SETTING, "Audio", "ON", List.of("Plays sounds"), List.of(new TileAction(ClickKind.LEFT, "Toggle"))),
            new PanelTile(14, PLAIN_ICON, 1, "Range", List.of(), false,
                new TileHint(HintKind.NUMBER, "2.5", true, List.of(), 0.5D, 8D, 0.5D), TileRole.SETTING, "Audio", "2.5", null,
                List.of()),
            new PanelTile(15, PLAIN_ICON, 1, "Mode", List.of(), false,
                new TileHint(HintKind.CHOICE, "FAST", true, List.of("SLOW", "FAST"), null, null, null), TileRole.SETTING, "",
                "FAST", null, List.of(new TileAction(ClickKind.LEFT, "Next"), new TileAction(ClickKind.RIGHT, "Previous"))),
            new PanelTile(22, PLAIN_ICON, 64, "Back", List.of(), false, null, TileRole.NAVIGATION, "", "", null, List.of())
        ));
  }

  static SkinView skin() {
    return skin(MenuSkin.builder("golemancy:golem", "golemancy").note("3/9").data("slot.19", "golem-core-1")
        .data("golem.body", "iron"));
  }

  private static SkinView skin(MenuSkin.Builder builder) {
    MenuSkin skin = builder
        .panel(new MenuSkin.Panel(0, 2, 3, 1, "Cores", MenuSkin.Tone.WARNING))
        .label(1, 0, 3, "Working", MenuSkin.Tone.ACTIVE, MenuSkin.Align.LEFT)
        .cell(19, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.WARNING, "core"))
        .cell(37, MenuSkin.Cell.of(MenuSkin.Role.STORE))
        .field(3, 0, 5).build();
    return new SkinView(301, 5, skin, List.of(new SkinView.SkinField(skin.fields().get(0), "logs")));
  }
}
