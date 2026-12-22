package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Axes leading Discovery, second ability: where a Worldsplitter throw lands, the mobs, unopened loot, spawners and
 * vaults around it show through walls for the thrower alone, and the nearest structure is named.
 */
public final class LongLook extends PairAbility<LongLook.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/axes_long_look"), 420);
  private static final Rgb LOOT = SkillMaterial.DISCOVERY_BRASS;
  private static final Rgb MOB = SkillMaterial.DISCOVERY_GLINT;
  private static final Set<Id> SPAWNERS = Set.of(Id.minecraft("spawner"), Id.minecraft("trial_spawner"),
      Id.minecraft("vault"));
  private static final String[] DIRECTIONS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
  private final Subscription landings;

  public LongLook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(Worldsplitter.ID);
    landings = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
        if (isRuntimeRegistered() && getActiveLevel(owner) > 0 && impact.world() != null
            && impact.world().uid().equals(owner.world().uid())) {
          fire(owner, null, impact, false, new Landing(impact));
        }
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(radius(level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000L, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc impact = landing.at();
    int level = use.level();
    double radius = radius(level);
    int ticks = Math.max(1, byLevel(getConfig().secondsByLevel, level) * 20);
    MarkPort marks = MarkPort.current();
    marks.clearViewer(getId().toString(), player.uuid());
    int shown = 0;
    for (LivingRef mob : mobs(impact, radius)) {
      reveal(player, mob, impact, ticks);
      shown++;
    }
    for (BlockRef block : KeenEyeScan.scanAround(player, impact, radius, getConfig().maxBlocks, LongLook::shows)) {
      reveal(player, block, impact, ticks);
      shown++;
    }
    name(player, impact);
    addStat(player, "axes.long-look.revealed", shown);
    show(player, impact, radius);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Living creatures within the radius, never players or armor stands, at most the configured count. */
  List<LivingRef> mobs(Loc impact, double radius) {
    Vec3 center = impact.position();
    double reach = radius * radius;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : impact.world().entitiesIn(Box.around(center, radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef)
            && !candidate.has(EntityTrait.ARMOR_STAND) && candidate.location().position().distanceSquared(center) <= reach)) {
      LivingRef living = (LivingRef) entity;
      if (!living.isDead() && found.size() < getConfig().maxMobs) {
        found.add(living);
      }
    }
    return found;
  }

  /** Spawners, trial spawners and vaults, and any container or suspicious block still holding its unrolled loot table. */
  static boolean shows(BlockRef block) {
    return SPAWNERS.contains(block.type()) || LootPort.current().lootTable(block) != null;
  }

  private void reveal(PlayerRef player, LivingRef mob, Loc impact, int ticks) {
    int delay = delay(impact, mob.location().position());
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || !mob.isValid() || mob.isDead()) {
        return;
      }
      int left = Math.max(1, ticks - delay);
      if (!AxesKit.mark(this, player, mob, MOB, true, left)) {
        ViewerGlowPort.current().setFor(LAYER, mob, player, MOB, left);
        return;
      }
      MarkPort.current().entityText(getId().toString(), "read-" + mob.uuid(), player, mob, readout(player, mob),
          MarkStyle.outline(MOB).seenThroughWalls(), left);
    }, delay);
  }

  private void reveal(PlayerRef player, BlockRef block, Loc impact, int ticks) {
    Vec3 corner = new Vec3(block.x(), block.y(), block.z());
    int delay = delay(impact, corner.add(0.5D, 0.5D, 0.5D));
    Rgb color = SPAWNERS.contains(block.type()) ? MOB : LOOT;
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline()) {
        return;
      }
      int left = Math.max(1, ticks - delay);
      MarkPort marks = MarkPort.current();
      if (!marks.renders(player) || !marks.box(getId().toString(), "block-" + block.x() + ":" + block.y() + ":" + block.z(),
          player, new Loc(block.world(), corner.x(), corner.y(), corner.z()), new Vec3(1D, 1D, 1D),
          MarkStyle.outline(color).seenThroughWalls(), left)) {
        KeenEyeScan.glimmer(this, player, block, color, left);
      }
    }, delay);
  }

  /** The Insight lines a revealed mob carries: its species, its health and whether the player has notes on it. */
  static List<String> readout(PlayerRef viewer, LivingRef mob) {
    String name = mob.customName() == null || mob.customName().isEmpty()
        ? Format.capitalizeWords(mob.type().path().replace('_', ' ')) : mob.customName();
    boolean noted = SpeciesBank.has(viewer, mob.type());
    return List.of(TextFormat.AQUA + name,
        TextFormat.RED + "❤ " + TextFormat.WHITE + Format.f(mob.health(), 0) + TextFormat.GRAY + "/" + Format.f(mob.maxHealth(), 0),
        noted ? TextFormat.YELLOW + "Noted" : TextFormat.DARK_GRAY + "Not noted");
  }

  /** Sixth Sense's nearest structure to the impact, named on the HUD with its distance and direction from the player. */
  private void name(PlayerRef player, Loc impact) {
    DiscoverySixthSense sense = PairAbility.owned(DiscoverySixthSense.ID, DiscoverySixthSense.class);
    if (sense == null) {
      return;
    }
    sense.nearestStructure(player, impact, (DiscoverySixthSense.@Nullable LocatedStructure found) -> {
      if (found == null || !player.isOnline() || !found.worldId().equals(player.world().uid())) {
        return;
      }
      Vec3 offset = new Vec3(found.x() - player.location().x(), 0D, found.z() - player.location().z());
      HudStatus.ambient(player, this, TextFormat.GOLD + found.name() + TextFormat.DARK_GRAY + " | " + TextFormat.YELLOW
          + Format.f(offset.length(), 0) + " " + direction(offset));
    });
  }

  static String direction(Vec3 offset) {
    double yaw = Math.toDegrees(Math.atan2(-offset.x(), offset.z()));
    int index = (int) Math.floorMod(Math.round(yaw / 45D), 8L);
    return DIRECTIONS[index];
  }

  private int delay(Loc impact, Vec3 at) {
    double speed = Math.max(0.1D, getConfig().outwardBlocksPerTick);
    return 1 + (int) (Math.sqrt(at.distanceSquared(impact.position())) / speed);
  }

  /** The eye ring at the impact: glyphs on the mod tier, a glyph ring on the pack tier, glint dust on plain. */
  private void show(PlayerRef player, Loc impact, double radius) {
    Loc ground = impact.add(0D, 0.05D, 0D);
    PackScene scene = PackScene.open(this, ground, 48D, getConfig().ringTicks + 12, FxKind.AESTHETIC, player, 1D);
    if (scene != null) {
      scene.part(PackLook.GLYPH_RING, MOB, Vec3.ZERO, new Vec3(1.2D, 1.2D, 1.2D),
          Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D)), 0.05D);
      scene.show();
      scene.later(getConfig().ringTicks, () -> scene.end(6, 1D));
    }
    FxArgs args = FxArgs.builder().number("radius", radius).build();
    cue(ground, new FxCue(AxesDeclarations.CUE_LONG_LOOK, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .ring(Particles.dust(MOB, 0.6F), 1.2D, 12, 0D)
            .particle(Particles.dust(LOOT, 0.5F), 4, 0D, 0.2D, 0D, 0.6D, 0D)
            .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 1.4F, Id.minecraft("item.spyglass.use"), 0.6F, 1.0F));
  }

  double radius(int level) {
    return Math.max(0D, byLevel(getConfig().radiusByLevel, level));
  }

  @Override
  public void unregister() {
    landings.cancel();
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  /** Where the throw landed. */
  private record Landing(Loc at) {
  }

  @ConfigDescription("Where your thrown axe lands, the mobs, unopened loot, spawners and vaults around it show through walls for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the impact that are revealed at levels 1, 2 and 3.", impact = "Higher values read a larger room from one throw.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Seconds the reveal lasts at levels 1, 2 and 3.", impact = "Higher values give more time to plan the way in.")
    int[] secondsByLevel = {10, 15, 20};
    @ConfigDoc(value = "Most mobs revealed by one throw.", impact = "Higher values show a crowded cave in full, at more cost.")
    int maxMobs = 48;
    @ConfigDoc(value = "Most blocks revealed by one throw.", impact = "Higher values show more loot in a dense structure, at more cost.")
    int maxBlocks = 32;
    @ConfigDoc(value = "How fast the outlines spread out from the impact, in blocks per tick.", impact = "Higher values light the whole area sooner.")
    double outwardBlocksPerTick = 4D;
    @ConfigDoc(value = "Ticks the eye ring stays at the impact.", impact = "Higher values keep the landing mark up longer.")
    int ringTicks = 30;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
