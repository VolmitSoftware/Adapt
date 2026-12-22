package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Seaborne leading Discovery, first ability: where a thrown trident lands, every creature around the impact glows for
 * the thrower alone, hostile and passive in their own colours, and chests and spawners show Keen Eye's outline. Other
 * players are revealed only when the trident hit them or they stand close and in plain view of the impact.
 */
public final class SonarTrident extends PairAbility<SonarTrident.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/seaborne_sonar_trident"), 300);
  private static final Rgb HOSTILE = SkillMaterial.HUNTER_BLOOD;
  private static final Rgb PASSIVE = SkillMaterial.SEABORNE_PRISMARINE;
  private static final Rgb PLAYER = SkillMaterial.DISCOVERY_BRASS;

  /** Where the trident landed and the creature it struck, if any. */
  private record Impact(Loc at, EntityRef struck) {
  }

  public SonarTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().glowTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Loc at;
    if (e.hitBlock() != null) {
      BlockRef hit = e.hitBlock();
      at = e.hitFace() == null ? hit.center() : hit.relative(e.hitFace()).center();
    } else {
      at = trident.location();
    }
    fire(player, null, at, false, new Impact(at, e.hitEntity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Impact impact = context(Impact.class);
    if (impact == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int ticks = byLevel(getConfig().glowTicksByLevel, level);
    ViewerGlowPort glow = ViewerGlowPort.current();
    int marked = 0;
    for (LivingRef living : SeaborneKit.around(player, impact.at(), radius)) {
      if (living instanceof PlayerRef other && !revealsPlayer(impact, other)) {
        continue;
      }
      if (glow.setFor(LAYER, living, player, colour(living), ticks)) {
        marked++;
      }
    }
    int outlined = outlineContainers(player, impact.at(), radius, ticks);
    if (marked + outlined <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "seaborne.sonar-trident.pings", 1);
    cue(impact.at(), new FxCue(SeaborneDeclarations.Cues.SONAR_TRIDENT,
            FxArgs.builder().number("radius", radius).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 1.2F), 16, 0.3D, 0.1D, 0.3D, 0.6D, 0D)
            .particle(Particles.BUBBLE, 6, 0D, 0.1D, 0D, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_CONDUIT_AMBIENT_SHORT, 0.7F, 0.7F));
    return Outcome.QUIET;
  }

  /** The struck player, or one close to the impact with nothing solid between; never an invisible one. */
  private boolean revealsPlayer(Impact impact, PlayerRef other) {
    if (Concealment.concealed(other)) {
      return false;
    }
    if (impact.struck() != null && impact.struck().uuid().equals(other.uuid())) {
      return true;
    }
    Vec3 from = impact.at().position();
    Vec3 to = other.eyeLocation().position();
    double distance = from.distance(to);
    if (distance > getConfig().playerRevealRadius) {
      return false;
    }
    return distance < 1.0E-3D
        || impact.at().world().rayTraceBlock(from, to.subtract(from).normalize(), distance, false) == null;
  }

  private static Rgb colour(LivingRef living) {
    if (living instanceof PlayerRef) {
      return PLAYER;
    }
    return living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY) ? HOSTILE : PASSIVE;
  }

  /** Keen Eye's outline on the chests and spawners around the impact; one bounded scan. */
  private int outlineContainers(PlayerRef player, Loc at, double radius, int ticks) {
    Adaptation<?> keenEye = owned(DiscoveryKeenEye.ID, DiscoveryKeenEye.class);
    if (keenEye == null) {
      return 0;
    }
    List<BlockRef> found = KeenEyeScan.scanAround(player, at, radius, getConfig().containerLimit,
        (BlockRef block) -> KeenEyeScan.isTarget(block.type()));
    for (BlockRef block : found) {
      KeenEyeScan.glimmer(keenEye, player, block, KeenEyeScan.isSpawner(block.type())
          ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, ticks);
    }
    return found.size();
  }

  @ConfigDescription("Where your thrown trident lands, every creature nearby glows for you through walls, and chests and spawners show Keen Eye's outline.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the impact that is revealed, in blocks, at levels 1, 2 and 3.", impact = "Higher values reveal more of the area around a throw.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How long a revealed creature or container stays outlined, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep the outlines longer.")
    int[] glowTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "How close to the impact another player must stand, in plain view of it, to be revealed. A player the trident hit is always revealed.", impact = "Higher values reveal more nearby players; 0 reveals only the player hit.")
    double playerRevealRadius = 6D;
    @ConfigDoc(value = "Most chests and spawners outlined per throw, nearest the impact first.", impact = "Higher values outline more containers per throw; Keen Eye's own hard cap is 8.")
    int containerLimit = KeenEyeScan.HARD_MAX_HIGHLIGHTS;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
