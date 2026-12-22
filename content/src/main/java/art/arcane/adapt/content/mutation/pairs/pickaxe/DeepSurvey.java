package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pickaxes leading Discovery, first ability: every Quarry Sense scan also reads the underground around you. The
 * generated structures stored in loaded chunks are outlined through the rock, and spawners, ancient debris and geodes
 * are marked a shorter way out. Nothing is loaded and nothing is searched off the scan's own sampled budget.
 */
public final class DeepSurvey extends PairAbility<DeepSurvey.Config> {
  private static final Id GLASS = Id.minecraft("light_blue_stained_glass");
  private static final Id SPYGLASS = Id.minecraft("item.spyglass.use");
  private static final float FILL = 0.12F;
  private static final int MAX_SCAN_SAMPLES = 2048;
  private Subscription scans = Subscription.NONE;

  public DeepSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ancient_debris"));
    requires(PickaxeSignals.QUARRY_SENSE);
  }

  @Override
  protected void onRuntimeActivated() {
    scans.cancel();
    scans = PickaxeQuarrySense.onScan(this::on);
  }

  @Override
  public void unregister() {
    scans.cancel();
    scans = Subscription.NONE;
    ViewerDisplayPort.current().clearChannel(channel());
    MarkPort.current().clearChannel(channel());
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().outlineRadiusByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().oreRadiusByLevel, level)), 2);
  }

  private void on(PickaxeQuarrySense.Scan scan) {
    PlayerRef player = scan.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, scan);
  }

  @Override
  public Outcome run(BlockUse use) {
    PickaxeQuarrySense.Scan scan = context(PickaxeQuarrySense.Scan.class);
    if (scan == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config config = getConfig();
    int level = use.level();
    WorldRef world = scan.world();
    Loc at = player.location();
    int outlineRadius = byLevel(config.outlineRadiusByLevel, level);
    List<SurveyReading.Outline> outlines = SurveyReading.around(world, at, outlineRadius, config.perKindCap);
    for (SurveyReading.Outline outline : outlines) {
      outline(player, world, outline);
    }
    readBlocks(player, byLevel(config.oreRadiusByLevel, level));
    String line = bearings(outlines, player);
    if (!line.isEmpty()) {
      HudStatus.show(player, line);
    }
    cue(at, new FxCue(PickaxesDeclarations.CUE_DEEP_SURVEY, FxArgs.builder().number("radius", outlineRadius)
            .integer("found", outlines.size()).build()), FxPriority.GAMEPLAY,
        FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, 18, 0, 1D, 0, 0.5D, 0.2D)
            .sound(SPYGLASS, 0.8F, 1.1F));
    return Outcome.QUIET;
  }

  private String channel() {
    return getId().toString();
  }

  private void outline(PlayerRef player, WorldRef world, SurveyReading.Outline found) {
    Box box = found.bounds();
    Loc minimum = new Loc(world, box.minX(), box.minY(), box.minZ());
    Vec3 size = new Vec3(box.widthX(), box.height(), box.widthZ());
    String key = "structure-" + found.kind() + "-" + (int) box.minX() + ":" + (int) box.minY() + ":" + (int) box.minZ();
    Rgb color = SkillMaterial.DISCOVERY_GLINT;
    int ticks = getConfig().outlineTicks;
    if (MarkPort.current().renders(player) && MarkPort.current().box(channel(), key, player, minimum, size,
        MarkStyle.outline(color).filled(FILL).seenThroughWalls(), ticks)) {
      return;
    }
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(GLASS);
    if (glass != null) {
      ViewerDisplayPort.current().showCuboid(channel(), key, player, minimum, size, glass, color, ticks);
    }
  }

  private void readBlocks(PlayerRef player, int radius) {
    Config config = getConfig();
    Set<Id> kinds = new HashSet<>();
    for (String name : config.blockKinds) {
      kinds.add(Id.minecraft(name));
    }
    BlockScan.around(player.location())
        .radius(Math.max(1, radius))
        .denseRadius(Math.min(config.denseRadius, Math.max(1, radius)))
        .maxSamples(Math.min(MAX_SCAN_SAMPLES, Math.max(1, config.maxBlockChecks)))
        .maxResults(Math.max(1, config.perKindCap * kinds.size()))
        .matching(kinds::contains)
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          if (!player.isOnline() || !player.world().uid().equals(result.world().uid())) {
            return;
          }
          PickaxeSignals.show(this, player, result.world(), capped(result.matches()), config.outlineTicks,
              DeepSurvey::blockColor);
        }))
        .build()
        .submit(this, player.uuid());
  }

  /** The nearest {@code perKindCap} matches of each block kind. */
  private List<BlockScan.Match> capped(List<BlockScan.Match> matches) {
    Map<Id, Integer> taken = new HashMap<>();
    List<BlockScan.Match> kept = new ArrayList<>();
    for (BlockScan.Match match : matches) {
      if (taken.merge(match.block(), 1, Integer::sum) <= getConfig().perKindCap) {
        kept.add(match);
      }
    }
    return kept;
  }

  private static Rgb blockColor(Id block) {
    return switch (block.path()) {
      case "ancient_debris" -> SkillMaterial.TRAGOUL_BLOOD;
      case "spawner" -> SkillMaterial.DISCOVERY_BRASS;
      default -> SkillMaterial.CHRONOS_AMETHYST;
    };
  }

  /** The nearest few structure kinds with their distance, such as {@code Trial Chambers 23m, Stronghold 41m}. */
  private String bearings(List<SurveyReading.Outline> outlines, PlayerRef player) {
    Map<Id, Double> nearest = new LinkedHashMap<>();
    for (SurveyReading.Outline outline : outlines) {
      nearest.putIfAbsent(outline.kind(), outline.distance());
    }
    List<String> parts = new ArrayList<>();
    for (Map.Entry<Id, Double> entry : nearest.entrySet()) {
      if (parts.size() >= getConfig().barKinds) {
        break;
      }
      parts.add(Format.capitalizeWords(entry.getKey().path().replace('_', ' ')) + " " + Math.round(entry.getValue()) + "m");
    }
    if (parts.isEmpty()) {
      return "";
    }
    return Text.key(PairMessages.signatureKey(getSlot()) + ".found").with("kinds", String.join(", ", parts)).resolve(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.protectionProbe()) {
      PickaxeSignals.clearShown(this, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    ViewerDisplayPort.current().clearViewer(channel(), e.player().uuid());
    MarkPort.current().clearViewer(channel(), e.player().uuid());
    BlockScan.cancel(this, e.player().uuid());
  }

  @ConfigDescription("Each Quarry Sense scan also outlines buried structures through the rock, and spawners, ancient debris and geodes a shorter way out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you whose structures are outlined, at levels 1, 2 and 3.", impact = "Higher values show structures farther away.")
    int[] outlineRadiusByLevel = {32, 48, 64};
    @ConfigDoc(value = "Blocks around you searched for spawners, ancient debris and geodes, at levels 1, 2 and 3.", impact = "Higher values find them farther away.")
    int[] oreRadiusByLevel = {16, 24, 32};
    @ConfigDoc(value = "Ticks the outlines stay shown.", impact = "Higher values keep them lit longer.")
    int outlineTicks = 300;
    @ConfigDoc(value = "Most outlines of each structure or block kind per scan.", impact = "Higher values show more of one kind at once.")
    int perKindCap = 12;
    @ConfigDoc(value = "Block kinds, as vanilla names, the block search marks.", impact = "Adding a kind marks it; removing one stops marking it.")
    String[] blockKinds = {"ancient_debris", "spawner", "budding_amethyst"};
    @ConfigDoc(value = "World blocks the block search reads per scan.", impact = "Higher values find more distant blocks but cost more; capped at Quarry Sense's own 2048.")
    int maxBlockChecks = 2048;
    @ConfigDoc(value = "Radius around you read block by block before the rest of the budget is spread out.", impact = "Higher values favor nearby finds.")
    int denseRadius = 6;
    @ConfigDoc(value = "Structure kinds named on the action bar.", impact = "Higher values list more kinds.")
    int barKinds = 4;
  }
}
