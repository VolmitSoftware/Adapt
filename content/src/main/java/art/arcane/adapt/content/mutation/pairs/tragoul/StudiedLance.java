package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.tragoul.CorpseLanceBolts;
import art.arcane.adapt.content.adaptation.tragoul.PairLanceChain;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Discovery, second ability: every kill throws an extra Corpse Lance at the creature you last read with
 * Omniscience, when it is within reach of the corpse, else at the nearest. A studied creature the lance hits is Exposed
 * and takes more damage from you for a few seconds. There is no spacing between lances; a stamp on lance kills ends a
 * chain after {@link PairLanceChain#MAX_GENERATION} generations.
 */
public final class StudiedLance extends LanceAbility<StudiedLance.Config> {
  private static final Rgb GOLD = new Rgb(214, 190, 120);

  private final Map<UUID, Readings> studied = playerState();
  private final Map<Key, Exposure> exposed = new ConcurrentHashMap<>();
  private Subscription reading = Subscription.NONE;

  public StudiedLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    requires(Omniscience.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().exposedBonusByLevel, level) * 100D, 0) + "%", 2);
  }

  @Override
  protected void onRuntimeActivated() {
    reading.cancel();
    reading = Omniscience.onRead((PlayerRef player, LivingRef creature) -> {
      if (getActiveLevel(player) > 0) {
        Studied next = new Studied(creature.uuid(), AdaptApi.clock().millis());
        studied.compute(player.uuid(), (UUID owner, Readings seen) ->
            new Readings(next, seen == null ? null : seen.except(next.target())));
      }
    });
  }

  @Override
  public void unregister() {
    reading.cancel();
    reading = Subscription.NONE;
    exposed.values().forEach((Exposure exposure) -> exposure.ring().end());
    exposed.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (exposed.isEmpty() || !(e.entity() instanceof LivingRef victim) || AbilityDamage.fixed(e)) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    if (attacker == null) {
      return;
    }
    Key key = new Key(attacker.uuid(), victim.uuid());
    Exposure exposure = exposed.get(key);
    if (exposure == null) {
      return;
    }
    if (AdaptApi.clock().millis() >= exposure.until() || getActiveLevel(attacker) <= 0) {
      exposed.remove(key, exposure);
      return;
    }
    e.setDamage(e.damage() * (1D + exposure.bonus()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (exposed.isEmpty()) {
      return;
    }
    UUID dead = e.entity().uuid();
    exposed.entrySet().removeIf((Map.Entry<Key, Exposure> entry) -> {
      boolean gone = entry.getKey().target().equals(dead);
      if (gone) {
        entry.getValue().ring().end();
      }
      return gone;
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    exposed.entrySet().removeIf((Map.Entry<Key, Exposure> entry) -> {
      boolean theirs = entry.getKey().owner().equals(owner);
      if (theirs) {
        entry.getValue().ring().end();
      }
      return theirs;
    });
  }

  @Override
  protected @Nullable LivingRef pick(PlayerRef player, int level, LivingRef corpse, Loc from, double range) {
    LivingRef read = studiedTarget(player, corpse.uuid());
    double reach = byLevel(getConfig().reachByLevel, level);
    if (read != null && read.isValid() && !read.isDead() && read.location().sameWorld(from)
        && read.location().distanceSquared(from) <= reach * reach && LanceShots.lanceable(this, player, corpse, read)) {
      return read;
    }
    return super.pick(player, level, corpse, from, range);
  }

  private @Nullable LivingRef studiedTarget(PlayerRef player, UUID corpse) {
    Readings readings = studied.get(player.uuid());
    Studied last = readings == null ? null : readings.except(corpse);
    if (last == null || AdaptApi.clock().millis() - last.at() > getConfig().memoryMillis) {
      return null;
    }
    EntityRef entity = AdaptApi.platform().host().entity(last.target());
    return entity instanceof LivingRef living ? living : null;
  }

  /** The same flight as every pair lance, with the target stamped one generation deeper while the lance strikes. */
  @Override
  protected void launch(PlayerRef player, int level, EntityDeathEvent death, Loc from, LivingRef target, double damage) {
    int generation = Math.min(PairLanceChain.MAX_GENERATION, PairLanceChain.generation(death.entity()) + 1);
    Runnable strike = () -> {
      PairLanceChain.stamp(target, generation, getId());
      strike(player, level, death, target, damage);
      if (target.isValid() && !target.isDead()) {
        PairLanceChain.stamp(target, 0);
      }
    };
    Optional<Bolt> lance = CorpseLanceBolts.lance(this, stuck(player, level), player, from, target, strike, () -> {
    });
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_WITHER_SHOOT, 0.3F, 2.0F);
    if (lance.isPresent()) {
      flight(player, level, lance.get(), target);
      return;
    }
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    Looks.tether(this, from, to, 6, GOLD, FxKind.AESTHETIC, player);
    AdaptApi.scheduler().runEntity(target, strike, DELAY_TICKS);
  }

  @Override
  protected void flight(PlayerRef player, int level, Bolt lance, LivingRef target) {
    Fx.attach(this, lance.entity(), new FxCue(TragOulDeclarations.CUE_STUDIED_LANCE,
        FxArgs.builder().integer("phase", 0).integer("ticks", getConfig().flightTicks).build()), FxKind.AESTHETIC, player);
  }

  @Override
  protected void landed(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, boolean killed) {
    Readings readings = studied.get(player.uuid());
    Studied last = readings == null ? null : readings.except(death.entity().uuid());
    if (killed || last == null || !last.target().equals(target.uuid())
        || AdaptApi.clock().millis() - last.at() > getConfig().memoryMillis) {
      return;
    }
    expose(player, level, target);
  }

  private void expose(PlayerRef player, int level, LivingRef target) {
    Key key = new Key(player.uuid(), target.uuid());
    Exposure before = exposed.get(key);
    if (before != null) {
      before.ring().end();
    }
    long millis = getConfig().exposedMillis;
    int ticks = (int) Math.max(1L, millis / 50L);
    FxAttach ring = Fx.attach(this, target, new FxCue(TragOulDeclarations.CUE_STUDIED_LANCE,
        FxArgs.builder().integer("phase", 1).integer("ticks", ticks).build()), FxKind.AESTHETIC, player);
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    if (!ring.active()) {
      fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).burst(Particles.ENCHANT, 8, 0.5D);
    }
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.25F, 1.6F);
    Exposure exposure = new Exposure(AdaptApi.clock().millis() + millis, byLevel(getConfig().exposedBonusByLevel, level), ring);
    exposed.put(key, exposure);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (exposed.remove(key, exposure)) {
        ring.end();
      }
    }, ticks);
  }

  /** Whether {@code owner} has {@code target} exposed right now. */
  boolean isExposed(UUID owner, UUID target) {
    Exposure exposure = exposed.get(new Key(owner, target));
    return exposure != null && AdaptApi.clock().millis() < exposure.until();
  }

  /** Looking back to land the killing blow must not erase the creature the player read just before it. */
  private record Readings(Studied current, @Nullable Studied previous) {
    private @Nullable Studied except(UUID excluded) {
      return current.target().equals(excluded) ? previous : current;
    }
  }

  private record Studied(UUID target, long at) {
  }

  private record Key(UUID owner, UUID target) {
  }

  private record Exposure(long until, double bonus, FxAttach ring) {
  }

  @ConfigDescription("Kills throw an extra lance at the creature you studied with Omniscience, which it leaves exposed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the corpse the studied creature may be at levels 1, 2 and 3.", impact = "Higher values let the lance reach a studied creature further away.")
    double[] reachByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Extra damage you deal to an exposed creature, as a fraction, at levels 1, 2 and 3.", impact = "Higher values make exposed creatures fall faster.")
    double[] exposedBonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "How long a creature stays exposed after a lance hits it, in milliseconds.", impact = "Higher values keep the extra damage longer.")
    long exposedMillis = 6_000L;
    @ConfigDoc(value = "How long a creature stays studied after Omniscience last read it, in milliseconds.", impact = "Higher values keep the lance's preference longer.")
    long memoryMillis = 30_000L;
    @ConfigDoc(value = "How many ticks the gold trail of a flying lance is drawn at most.", impact = "Keep it at or above the lance's own flight time.")
    int flightTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
