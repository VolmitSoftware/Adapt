package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Kinetics, second ability: Slipstream's slide keeps a skate's slick under you, holding its speed
 * through the slide and carrying on past its end.
 */
public final class SlickSlide extends PairAbility<SlickSlide.Config> {
  private static final Id CUE_FROST = Id.adapt("agility/slick_slide");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SlickSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_ice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 1) + "x", 1);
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
    PlayerRef player = use.player();
    Vec3 thrown = AgilityMoves.thrown(player).withY(0D);
    if (thrown.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    new Skate(player, thrown.normalize(), thrown.length(), byLevel(getConfig().lengthByLevel, use.level())).step();
    return Outcome.INSTANT;
  }

  /** Holds the slide's speed while it lasts, then for its length again times the extra share. */
  private final class Skate {
    private final PlayerRef player;
    private final Vec3 direction;
    private final double speed;
    private final double length;
    private int slid;
    private int extra = -1;

    private Skate(PlayerRef player, Vec3 direction, double speed, double length) {
      this.player = player;
      this.direction = direction;
      this.speed = speed;
      this.length = length;
    }

    private void step() {
      if (!player.isOnline() || player.isDead() || slid > getConfig().maxTicks) {
        return;
      }
      if (AgilityMoves.sliding(player)) {
        slid++;
      } else if (extra < 0) {
        extra = (int) Math.round(slid * (length - 1D));
      } else if (extra-- <= 0) {
        return;
      }
      if (player.isOnGround()) {
        Vec3 now = player.velocity();
        double kept = speed * getConfig().keepPerTick;
        double horizontal = now.withY(0D).length();
        if (horizontal < kept) {
          MotionPush.velocity(player, new Vec3(direction.x() * kept, now.y(), direction.z() * kept));
        }
        if ((slid + extra) % 4 == 0) {
          cue(player.location(), AgilityMoves.cue(CUE_FROST, SlickSlide.this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.SNOWFLAKE, 2, 0.2D));
        }
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }
  }

  @ConfigDescription("Slipstream's slide holds its speed and runs longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slide length against a plain slide at levels 1, 2 and 3.", impact = "Higher values carry a slide much farther.")
    double[] lengthByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Share of the slide's starting speed kept under you while it runs.", impact = "Higher values keep slides faster.")
    double keepPerTick = 0.8D;
    @ConfigDoc(value = "Ticks a slide is followed at most.", impact = "Higher values allow longer slides.")
    int maxTicks = 120;
  }
}
