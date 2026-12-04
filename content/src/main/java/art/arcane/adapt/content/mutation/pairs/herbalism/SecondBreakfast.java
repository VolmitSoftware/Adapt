package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityMarathoner;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Agility, first ability: a meal through Herbalist's Hippo puts you at running speed at once, and
 * sprinting and sprint jumps cost no hunger for a while after.
 */
public final class SecondBreakfast extends PairAbility<SecondBreakfast.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private final Map<UUID, Long> freeUntil = new ConcurrentHashMap<>();

  public SecondBreakfast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fillByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().freeSprintMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(e.item().type())
        || HerbalismParts.level(HerbalismHungryHippo.ID, player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExhaustionEvent e) {
    PlayerRef player = e.player();
    Long until = freeUntil.get(player.uuid());
    if (until == null || e.exhaustion() <= 0F || !AgilityMarathoner.isSprintExhaustion(e.reason(), player.isSprinting())) {
      return;
    }
    if (System.currentTimeMillis() > until) {
      freeUntil.remove(player.uuid(), until);
      return;
    }
    e.setExhaustion(0F);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    freeUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long free = byLevel(getConfig().freeSprintMillisByLevel, use.level());
    freeUntil.put(player.uuid(), System.currentTimeMillis() + free);
    double fill = byLevel(getConfig().fillByLevel, use.level());
    int amplifier = (int) Math.floor(fill * getConfig().topSpeedAmplifier);
    int ticks = (int) (free / 50L);
    player.addEffect(EffectInstance.of(SPEED, ticks, Math.max(0, amplifier)).withParticles(false));
    HerbalismFidelity.cue(this, player.location(), "breakfast_dash", FxArgs.builder().vector("direction", player.location().direction()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 8, 0, 0.1D, 0, 0.4D, 0.02D));
    FxAttach trail = Fx.attach(this, player, FxCue.of(HerbalismFidelity.cueId("leaf_trail")), FxKind.AESTHETIC, player);
    if (trail.active()) {
      AdaptApi.scheduler().runEntity(player, trail::end, Math.max(1L, ticks));
    }
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("A Hippo meal puts you near top running speed at once and waives sprint hunger for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of top running speed the meal fills at once at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values start you faster.")
    double[] fillByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Speed amplifier a full fill gives; a partial fill gives its share, rounded down.", impact = "Higher values make a full fill faster.")
    int topSpeedAmplifier = 1;
    @ConfigDoc(value = "How long sprinting costs no hunger after the meal at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the free sprint longer.")
    long[] freeSprintMillisByLevel = {10_000L, 20_000L, 30_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
