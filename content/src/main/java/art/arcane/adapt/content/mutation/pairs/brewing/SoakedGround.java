package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Brewing leading Excavation, first ability: your splash brew landing on dirt, sand, gravel, clay or mud soaks into a
 * 3 by 3 patch, and mobs standing on it keep getting the effect for a few seconds while it lasts. Lingering Brew makes
 * the patch last longer.
 */
public final class SoakedGround extends PairAbility<SoakedGround.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final int PULSE_TICKS = 20;

  public SoakedGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().patchMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().effectMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = e.hitBlock();
    if (hit == null || !Potions.Type.SPLASH.material().equals(e.projectile().item().type())
        || !ExcavationSoftFall.isSoftGround(hit.type())) {
      return;
    }
    PlayerRef thrower = Brews.brewerThrew(e.projectile(), e.projectile().item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      fire(thrower, null, hit.center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || e.hitBlock() == null) {
      return Outcome.MISSED;
    }
    int effectTicks = (int) (byLevel(getConfig().effectMillisByLevel, use.level()) / 50L);
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.projectile().item())) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        effects.add(Brews.withDuration(effect, Math.min(effect.durationTicks(), effectTicks)));
      }
    }
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockRef center = e.hitBlock();
    long patchTicks = Math.round(byLevel(getConfig().patchMillisByLevel, use.level()) / 50D * lingeringBonus(use.player()));
    Box patch = new Box(center.x() - 1D, center.y() + 1D, center.z() - 1D, center.x() + 2D, center.y() + 2.5D,
        center.z() + 2D);
    AtomicInteger pulses = new AtomicInteger((int) Math.max(1L, patchTicks / PULSE_TICKS));
    boolean drawn = clouds.open(center.center().add(0D, 0.5D, 0D), 1.5D, (int) patchTicks, Rgb.of(0x5A7FA0), false).isPresent();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatAt(center.location(), () -> {
      for (EntityRef entity : center.world().entitiesIn(patch, (EntityRef candidate) -> candidate instanceof LivingRef)) {
        for (EffectInstance effect : effects) {
          Brews.give((LivingRef) entity, effect);
        }
      }
      if (!drawn) {
        fx(center.center().add(0D, 0.6D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player())
            .particle(Particles.SPLASH, 6, 1D, 0.1D, 1D, 0D, 0D);
      }
      if (pulses.decrementAndGet() <= 0 && task.get() != null) {
        task.get().cancel();
      }
    }, 0L, PULSE_TICKS));
    return Outcome.INSTANT;
  }

  private double lingeringBonus(PlayerRef player) {
    BrewingLingering lingering = PairAbility.owned(BrewingLingering.ID, BrewingLingering.class);
    if (lingering == null || !lingering.isEnabled() || Brews.parentLevel(lingering, player) <= 0) {
      return 1D;
    }
    return 1D + getConfig().lingeringBonus;
  }

  @ConfigDescription("Your splash brew on soft ground soaks into a patch that doses mobs standing on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the patch lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the patch working longer.")
    long[] patchMillisByLevel = {6_000L, 10_000L, 14_000L};
    @ConfigDoc(value = "How long each dose from the patch lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave mobs affected longer.")
    long[] effectMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Extra patch time with Lingering Brew learned, as a share.", impact = "Higher values reward Lingering Brew more.")
    double lingeringBonus = 0.5D;
  }
}
