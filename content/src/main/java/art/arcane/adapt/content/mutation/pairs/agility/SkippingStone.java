package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Agility leading Seaborne, first ability: a slide that runs off land onto water skips across its surface like a
 * stone, and when you finally sink, the run carries into the swim as Dolphin's Grace.
 */
public final class SkippingStone extends PairAbility<SkippingStone.Config> {
  private static final Id CUE_SKIP = Id.adapt("agility/skipping_stone");
  private static final Id WATER = Id.minecraft("water");
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SkippingStone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().skipBlocksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().graceTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    new Skip(use.player(), byLevel(getConfig().skipBlocksByLevel, use.level()),
        (int) byLevel(getConfig().graceTicksByLevel, use.level())).step();
    return Outcome.INSTANT;
  }

  /** Keeps a sliding player on the water's surface until the skip length is used, then grants Dolphin's Grace. */
  private final class Skip {
    private final PlayerRef player;
    private final double blocks;
    private final int graceTicks;
    private double skipped;
    private boolean onWater;
    private int ticks;

    private final Surface surface;

    private Skip(PlayerRef player, double blocks, int graceTicks) {
      this.player = player;
      this.blocks = blocks;
      this.graceTicks = graceTicks;
      this.surface = SurfacePort.current().grant(player, new SurfaceSpec(getId(), SurfaceSpec.Medium.WATER, 1.5D,
          getConfig().maxTicks)).orElse(null);
    }

    private void step() {
      if (!player.isOnline() || ticks++ > getConfig().maxTicks) {
        return;
      }
      BlockRef feet = player.world().blockAt(player.location());
      boolean water = WATER.equals(feet.type()) || WATER.equals(feet.relative(BlockFace.DOWN).type());
      if (water && skipped < blocks) {
        onWater = true;
        Vec3 velocity = player.velocity();
        skipped += Math.max(player.movement().withY(0D).length(), 0.1D);
        if (surface == null) {
          MotionPush.velocity(player, velocity.withY(Math.max(velocity.y(), 0D) + getConfig().skipLift));
        }
        if (ticks % 3 == 0) {
          cue(player.location(), AgilityMoves.cue(CUE_SKIP, SkippingStone.this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
              .burst(Particles.SPLASH, 4, 0.3D)
              .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.3F, 1.6F));
        }
      } else if (onWater) {
        if (surface != null) {
          surface.end();
        }
        player.addEffect(EffectInstance.of(DOLPHINS_GRACE, graceTicks, 0));
        return;
      } else if (!AgilityMoves.sliding(player)) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }
  }

  @ConfigDescription("A slide onto water skips across it, and sinking turns the run into Dolphin's Grace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of water one slide skips at levels 1, 2 and 3.", impact = "Higher values cross wider water.")
    double[] skipBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks of Dolphin's Grace when you sink at levels 1, 2 and 3.", impact = "Higher values carry the run into the swim longer.")
    long[] graceTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Upward push each tick while skipping, in blocks per tick.", impact = "Higher values keep you higher over the water.")
    double skipLift = 0.06D;
    @ConfigDoc(value = "Ticks a skip lasts at most.", impact = "Higher values allow slower skips.")
    int maxTicks = 60;
  }
}
