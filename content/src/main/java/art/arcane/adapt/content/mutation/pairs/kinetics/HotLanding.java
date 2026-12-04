package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.nether.NetherAshwalker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Kinetics leading Nether, first ability: a smash on Nether ground throws a ring of fire and sets what it throws burning. */
public final class HotLanding extends PairAbility<HotLanding.Config> {
  private static final Id CUE_RIPPLE = Id.adapt("kinetics/hot_ripple");
  private static final Id FIRE = Id.minecraft("fire");
  private static final Set<String> NETHER_GROUND = Set.of("netherrack", "basalt", "polished_basalt", "smooth_basalt",
      "magma_block", "blackstone", "soul_soil", "crimson_nylium", "warped_nylium");
  private static final int RING_POINTS = 16;
  private static final int FLOOR_SEARCH = 4;

  public HotLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_bricks"));
    requires(KineticsWindburst.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().ringRadiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0 || KineticsKit.learned(KineticsWindburst.ID, p) <= 0) {
      return;
    }
    BlockRef ground = floor(p);
    if (ground.type().isMinecraft() && NETHER_GROUND.contains(ground.type().path())) {
      fire(p, e.target(), ground.center(), false, ground);
    }
  }

  /**
   * The first solid block under the smasher. A smash lands while the attacker is still in the air, up to its reach
   * above the floor, so the block right under the feet is usually air.
   */
  private static BlockRef floor(PlayerRef p) {
    BlockRef at = KineticsKit.ground(p);
    for (int down = 0; down < FLOOR_SEARCH && !at.isSolid() && at.y() > p.world().minHeight(); down++) {
      at = at.relative(BlockFace.DOWN);
    }
    return at;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef ground = context(BlockRef.class);
    PlayerRef p = use.player();
    if (ground == null) {
      return Outcome.MISSED;
    }
    int radius = byLevel(getConfig().ringRadiusByLevel, use.level());
    ShockPort.current().shock(ground.center().add(0D, 0.6D, 0D), new ShockSpec(radius, 0.8D, 6, p));
    cue(ground.center().add(0D, 0.6D, 0D), new FxCue(CUE_RIPPLE, KineticsKit.args(this).number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    int lit = 0;
    for (int i = 0; i < RING_POINTS; i++) {
      double angle = (Math.PI * 2D * i) / RING_POINTS;
      BlockRef floor = ground.relative((int) Math.round(Math.cos(angle) * radius), 0, (int) Math.round(Math.sin(angle) * radius));
      BlockRef above = floor.relative(BlockFace.UP);
      if (floor.isSolid() && above.isAir() && canBlockPlace(p, above.location())) {
        above.setType(FIRE, true);
        lit++;
      }
    }
    int burn = byLevel(getConfig().burnTicksByLevel, use.level());
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().burstRadius, KineticsKit.MAX_CREATURES)) {
      foe.setFireTicks(Math.max(foe.fireTicks(), burn));
      lit++;
    }
    if (KineticsKit.learned(NetherAshwalker.ID, p) > 0) {
      AdaptApi.scheduler().runEntity(p, () -> p.setFireTicks(0), 1L);
    }
    return lit > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A mace smash on netherrack, basalt or magma throws a ring of fire, and everything Windburst throws burns.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire ring radius at levels 1, 2 and 3, in blocks.", impact = "Higher values ring a wider area.")
    int[] ringRadiusByLevel = {2, 3, 4};
    @ConfigDoc(value = "Burn time on thrown mobs at levels 1, 2 and 3, in ticks.", impact = "Higher values burn them longer.")
    int[] burnTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Reach of the burst that sets mobs burning, in blocks; matches Windburst.", impact = "Higher values burn mobs farther out.")
    double burstRadius = 5D;
  }
}
