package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.SeekTrail;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Golemancy, first ability: your arrows seek the mob your nearest golem is fighting, as Heartseeker
 * does, with no lock needed, and they never hit your golems.
 */
public final class SpotterShot extends PairAbility<SpotterShot.Config> {
  /** Spotter Shot's streak: fletching green at the tail into a copper head. */
  static final SeekTrail.Colors STREAK = new SeekTrail.Colors(SkillMaterial.RANGED_LIGHT, SkillMaterial.GOLEMANCY_COPPER);
  static final ParticleSpec ACCENT = Particles.dust(SkillMaterial.RANGED_LIGHT, 0.5F);
  static final Id PASS_SOUND = Id.minecraft("block.copper.step");
  static final double EYE_SHARE = 0.85D;
  static final long SIGHT_TICKS = 10L;
  private static final int PASS_LIMIT = 256;
  private final SeekingArrows seekers = new SeekingArrows();
  private final Set<String> passes = ConcurrentHashMap.newKeySet();

  public SpotterShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().turnShareByLevel, level), 0), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !seekers.isEmpty();
  }

  @Override
  public void onTick() {
    seekers.steer();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.hitEntity() == null ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0 && OwnedGolems.ownedBy(e.hitEntity(), player.uuid())) {
      e.setCancelled(true);
      if (passes.size() > PASS_LIMIT) {
        passes.clear();
      }
      if (passes.add(e.projectile().uuid() + ":" + e.hitEntity().uuid())) {
        Fx.now(this, e.hitEntity(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(PASS_SOUND, 0.35F, 1.4F);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    for (MobRef golem : OwnedGolems.near(player, byLevel(getConfig().golemRangeByLevel, use.level()))) {
      LivingRef foe = golem.target();
      if (foe != null && foe.isValid() && !foe.isDead() && !foe.uuid().equals(player.uuid()) && canDamageTarget(player, foe)) {
        double turn = Math.toRadians(getConfig().heartseekerTurnDegrees * byLevel(getConfig().turnShareByLevel, use.level()));
        seekers.track(ArrowShots.arrow(shot), foe, turn, getConfig().seekTicks, getConfig().seekRange, this, ACCENT, STREAK);
        sight(player, golem, foe);
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  /**
   * Shows the shooter alone which golem spotted the foe: a sight line from the golem's head to the foe for a moment,
   * with a sound in the golem's own material. Nothing when the foe is hidden from the shooter.
   */
  private void sight(PlayerRef player, MobRef golem, LivingRef foe) {
    if (Concealment.hiddenFrom(player, foe)) {
      return;
    }
    double eye = golem.height() * EYE_SHARE;
    Lock lock = lock(GolemBody.of(golem).orElse(GolemBody.IRON));
    FxAttach attach = Fx.attachOwn(this, player, new FxCue(RangedFidelity.CUE_SPOTTER_SIGHT, FxArgs.builder()
        .entity("golem", golem.uuid()).entity("foe", foe.uuid()).number("eye", eye)
        .number("foe_mid", foe.height() * 0.5D).id("sound", lock.sound()).number("pitch", lock.pitch()).build()),
        FxKind.AESTHETIC);
    if (attach.active()) {
      AdaptApi.scheduler().runEntity(player, attach::end, SIGHT_TICKS);
      return;
    }
    Fx.now(this, golem.location().add(0D, eye, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.dust(SkillMaterial.GOLEMANCY_RUNE, 0.8F), 4, 0D, 0D, 0D, 0.1D, 0D)
        .sound(lock.sound(), 0.4F, lock.pitch());
    Fx.now(this, foe.location().add(0D, foe.height() * 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.WAX_OFF, 3, 0D, 0D, 0D, 0.2D, 0D);
  }

  /** The sound a golem of {@code body} makes as its head turns to the foe. */
  static Lock lock(GolemBody body) {
    return switch (body) {
      case IRON -> new Lock(Id.minecraft("block.chain.place"), 1.5F);
      case COPPER -> new Lock(Id.minecraft("block.copper.hit"), 1.3F);
      case FROST -> new Lock(Id.minecraft("block.powder_snow.step"), 1.4F);
      case BONE -> new Lock(Id.minecraft("block.bone_block.hit"), 1.4F);
    };
  }

  record Lock(Id sound, float pitch) {
  }

  @ConfigDescription("Arrows seek the mob your nearest golem is fighting and pass through your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks from you within which a fighting golem guides your arrows, at levels 1, 2 and 3.", impact = "Higher values follow golems farther away.")
    double[] golemRangeByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Share of Heartseeker's turn the arrows get at levels 1, 2 and 3.", impact = "Higher values bend arrows harder toward the mob.")
    double[] turnShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Heartseeker's turn per tick, in degrees, that the share applies to.", impact = "Higher values make tighter turns at every level.")
    double heartseekerTurnDegrees = 12D;
    @ConfigDoc(value = "Blocks within which an arrow keeps seeking the mob.", impact = "Higher values seek farther targets.")
    double seekRange = 48D;
    @ConfigDoc(value = "Ticks an arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 60;
  }
}
