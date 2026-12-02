package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Hunter, second ability: a slide into a mob's legs sweeps it, holding it in place as a snare would,
 * and your first hit on it lands with Predator Focus already built.
 */
public final class SlidingTackle extends PairAbility<SlidingTackle.Config> {
  private static final Id CUE_TRIP = Id.adapt("agility/sliding_tackle");
  private static final Id LAYER_TRIPPED = LayerLook.declare(Id.adapt("agility/tripped"), LayerLook.crack(LayerLook.Anchor.FEET));
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);
  private final Map<UUID, UUID> swept = playerState();

  public SlidingTackle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 1), 1);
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
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, 1, () -> AgilityMoves.sliding(player),
        (LivingRef target) -> getActiveDamageLevel(player, target) > 0
            && fire(player, target, target.location(), false));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!swept.isEmpty() && e.damager() instanceof PlayerRef player
        && e.entity().uuid().equals(swept.get(player.uuid()))) {
      swept.remove(player.uuid());
      e.setDamage(e.damage() + (getConfig().focusStacks * getConfig().damagePerStack));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    int ticks = (int) byLevel(getConfig().holdTicksByLevel, use.level());
    target.setVelocity(Vec3.ZERO);
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().holdAmplifier));
    swept.put(use.player().uuid(), target.uuid());
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(LAYER_TRIPPED).forTicks(ticks));
    }
    cue(target.location(), AgilityMoves.cue(CUE_TRIP, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> {
      MotionRigs.gust(this, target.location(), 0.3D, 1.5D, 9, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, use.player());
      MotionRigs.impact(this, target.location().add(0D, 0.6D, 0D), 1.0D, Rgb.of(0xFFFFFF), 6, FxKind.AESTHETIC, use.player());
      fx.sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.8F, 1F);
    });
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A slide into a mob holds it in place and primes your first hit on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the mob is held at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    long[] holdTicksByLevel = {20L, 30L, 40L};
    @ConfigDoc(value = "Slowness amplifier that holds the mob.", impact = "Higher values hold it tighter.")
    int holdAmplifier = 6;
    @ConfigDoc(value = "Predator Focus stacks the first hit starts with.", impact = "Higher values hit harder.")
    int focusStacks = 2;
    @ConfigDoc(value = "Bonus damage per stack on that hit.", impact = "Higher values hit harder.")
    double damagePerStack = 1D;
    @ConfigDoc(value = "Ticks of the slide that can sweep.", impact = "Higher values sweep further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a mob must come to be swept, in blocks.", impact = "Higher values sweep wider.")
    double reach = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
