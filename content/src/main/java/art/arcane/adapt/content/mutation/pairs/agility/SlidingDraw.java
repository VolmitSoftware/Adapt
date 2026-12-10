package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Ranged, second ability: drawing a bow during a slide holds the slide's speed, and the slide carries
 * on a little longer while the bow stays drawn; loosing the arrow ends it.
 */
public final class SlidingDraw extends PairAbility<SlidingDraw.Config> {
  private static final Id CUE_LOOSE = Id.adapt("agility/sliding_draw");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);
  private final Map<UUID, Boolean> loosed = playerState();

  public SlidingDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().extraTicksByLevel, level) * 50L, 2), 1);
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.shooter() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      loosed.put(player.uuid(), true);
      if (AgilityMoves.sliding(player)) {
        cue(player.location().add(0D, 0.4D, 0D), AgilityMoves.cue(CUE_LOOSE, this), FxPriority.TRAIL, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> { });
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 thrown = AgilityMoves.thrown(player).withY(0D);
    if (thrown.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    loosed.remove(player.uuid());
    hold(player, thrown.normalize(), thrown.length() * getConfig().keepShare,
        (int) byLevel(getConfig().extraTicksByLevel, use.level()), getConfig().maxTicks);
    return Outcome.INSTANT;
  }

  /** Each tick a bow is drawn, keeps the slide's speed; past the slide's end only for {@code extra} ticks. */
  private void hold(PlayerRef player, Vec3 direction, double speed, int extra, int ticksLeft) {
    if (!player.isOnline() || ticksLeft <= 0 || loosed.remove(player.uuid()) != null) {
      return;
    }
    boolean sliding = AgilityMoves.sliding(player);
    if (!sliding && extra <= 0) {
      return;
    }
    if (drawing(player) && player.isOnGround()) {
      Vec3 now = player.velocity();
      if (now.withY(0D).length() < speed) {
        MotionPush.velocity(player, new Vec3(direction.x() * speed, now.y(), direction.z() * speed));
      }
    } else if (!sliding) {
      return;
    }
    int nextExtra = sliding ? extra : extra - 1;
    AdaptApi.scheduler().runEntity(player, () -> hold(player, direction, speed, nextExtra, ticksLeft - 1), 1L);
  }

  private boolean drawing(PlayerRef player) {
    ItemRef using = player.activeItem();
    return ShotFilter.launcher(getConfig().launchers, using);
  }

  @ConfigDescription("Drawing a bow during a slide keeps its speed and stretches it a little.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the slide carries on past its end while drawing, at levels 1, 2 and 3.", impact = "Higher values stretch drawn slides further.")
    long[] extraTicksByLevel = {10L, 15L, 20L};
    @ConfigDoc(value = "Share of the slide's starting speed kept while drawing.", impact = "Higher values keep drawn slides faster.")
    double keepShare = 0.8D;
    @ConfigDoc(value = "Ticks a slide is followed at most.", impact = "Higher values allow longer slides.")
    int maxTicks = 120;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
  }
}
