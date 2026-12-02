package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Hunter, second ability: sweet berry bushes you planted hurt and slow mobs inside them a second
 * time, and a mob caught in one leaves you a Blood Trail.
 */
public final class ThornHedge extends PairAbility<ThornHedge.Config> {
  private static final Rgb THORN_BLOOD = new Rgb(160, 30, 30);
  private static final DataKey<String> PLANTER = DataKey.adapt("thorn-hedge-planter", DataCodecs.STRING);
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_TRACKED = 256;
  private final Map<UUID, Long> stungAt = new ConcurrentHashMap<>();
  private final HunterWounds wounds = new HunterWounds(this, (PlayerRef p) -> {
  });

  public ThornHedge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().extraDamage, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().trailMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !wounds.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(MAX_TRACKED, new HunterWounds.Style(0.6D, 10));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (BUSH.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      e.block().data().set(PLANTER, e.player().uuid().toString());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityInsideBlockEvent e) {
    BlockRef bush = e.block();
    EntityRef entity = e.entity();
    if (!BUSH.equals(bush.type()) || !(entity instanceof LivingRef mob) || entity instanceof PlayerRef
        || !entity.has(EntityTrait.MONSTER) || mob.isDead() || !bush.hasData()) {
      return;
    }
    String planter = bush.data().get(PLANTER);
    PlayerRef owner = planter == null ? null : AdaptApi.platform().host().player(UUID.fromString(planter));
    if (owner == null || getActiveLevel(owner) <= 0 || !owner.world().uid().equals(bush.world().uid())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = stungAt.get(mob.uuid());
    if (last != null && now - last < getConfig().stingIntervalMillis) {
      return;
    }
    if (stungAt.size() > MAX_TRACKED) {
      stungAt.clear();
    }
    stungAt.put(mob.uuid(), now);
    fire(owner, mob, bush.center(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    wounds.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    if (mob == null || mob.isDead()) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    mob.damage(getConfig().extraDamage, BUSH);
    mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    long trailTicks = byLevel(getConfig().trailMillisByLevel, use.level()) / 50L;
    wounds.mark(owner, mob, trailTicks, getConfig().trailRange, MAX_TRACKED);
    ExcavationFidelity.outline(getId().toString(), owner, mob, THORN_BLOOD, (int) trailTicks);
    HerbalismFidelity.cue(this, mob.location().add(0D, 0.5D, 0D), "thorn_prick", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sweet berry bushes you planted hurt and slow mobs twice as much and start a Blood Trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage a bush deals each sting.", impact = "Higher values make hedges deadlier.")
    double extraDamage = 1D;
    @ConfigDoc(value = "Least time between stings on one mob, in milliseconds.", impact = "Lower values sting more often.")
    long stingIntervalMillis = 500L;
    @ConfigDoc(value = "Slowness each sting applies, in ticks.", impact = "Higher values hold mobs in the hedge longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier, 0 for Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "How long the Blood Trail lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let you track the mob longer.")
    long[] trailMillisByLevel = {5_000L, 10_000L, 15_000L};
    @ConfigDoc(value = "How far from the mob you still see its trail, in blocks.", impact = "Higher values show trails from farther away.")
    double trailRange = 48D;
  }
}
