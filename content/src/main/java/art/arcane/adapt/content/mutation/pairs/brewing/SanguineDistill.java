package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Trag'Oul, first ability: blood globes feed your stand. A globe is used up when it is picked up, so
 * picking one up stores a blood charge; the next brew finishing at your stand spends it and raises some of its
 * potions one level past their cap, and while such a potion runs on you Soul Siphon heals more.
 */
public final class SanguineDistill extends PairAbility<SanguineDistill.Config> {
  static final DataKey<Byte> GLOBE = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);
  static final DataKey<Byte> SANGUINE = DataKey.adapt("sanguine_brew", DataCodecs.BYTE);
  private static final int MAX_AMPLIFIER = 2;
  private final Map<UUID, Integer> charges = new ConcurrentHashMap<>();
  private final Map<UUID, Long> fedUntil = new ConcurrentHashMap<>();

  public SanguineDistill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_wart_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().potionsByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().siphonBonusByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityPickupItemEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && e.item().data().has(GLOBE)
        && TragOulDeclarations.isBloodGlobe(e.item().item())) {
      charges.merge(player.uuid(), 1, (Integer a, Integer b) -> Math.min(getConfig().maxCharges, a + b));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && charges.getOrDefault(owner, 0) > 0 && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.item().data().has(SANGUINE) || !Brews.brewedBy(e.item(), player)) {
      return;
    }
    long longest = 0L;
    for (EffectInstance effect : Brews.effects(e.item())) {
      longest = Math.max(longest, effect.durationTicks() * 50L);
    }
    fedUntil.put(player.uuid(), System.currentTimeMillis() + longest);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef attacker = attacker(e);
    Long until = attacker == null ? null : fedUntil.get(attacker.uuid());
    if (e.isCancelled() || until == null || until < System.currentTimeMillis() || e.finalDamage() <= 0D) {
      return;
    }
    TragoulSoulSiphon siphon = PairAbility.owned(TragoulSoulSiphon.ID, TragoulSoulSiphon.class);
    int siphonLevel = siphon == null || !siphon.isEnabled() ? 0 : Brews.parentLevel(siphon, attacker);
    int level = getActiveLevel(attacker);
    if (siphonLevel <= 0 || level <= 0) {
      return;
    }
    double extra = Math.min(getConfig().maxExtraPerHit,
        e.finalDamage() * siphon.getHealPercent(siphonLevel) * byLevel(getConfig().siphonBonusByLevel, level));
    attacker.setHealth(Math.min(attacker.maxHealth(), attacker.health() + extra));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().potionsByLevel, use.level());
    int raised = 0;
    for (int slot = 0; slot < e.results().size() && raised < left; slot++) {
      ItemRef potion = e.results().get(slot);
      List<EffectInstance> effects = Brews.effects(potion);
      if (effects.isEmpty() || potion.data().has(SANGUINE)) {
        continue;
      }
      List<EffectInstance> higher = new ArrayList<>(effects.size());
      for (EffectInstance effect : effects) {
        higher.add(Brews.instant(effect.type()) || effect.amplifier() >= MAX_AMPLIFIER ? effect
            : EffectInstance.of(effect.type(), effect.durationTicks(), effect.amplifier() + 1).withParticles(effect.particles()));
      }
      Brews.setEffects(potion, higher);
      potion.data().set(SANGUINE, (byte) 1);
      ItemVariants.apply(potion, ItemVariants.BLOOD_RED);
      e.results().set(slot, potion);
      raised++;
    }
    if (raised <= 0) {
      return Outcome.MISSED;
    }
    charges.computeIfPresent(use.player().uuid(), (UUID id, Integer count) -> count <= 1 ? null : count - 1);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.BLOOD_FILL), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.particle(Particles.DAMAGE_INDICATOR, 8, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private static PlayerRef attacker(EntityDamageByEntityEvent e) {
    if (e.causingEntity() instanceof PlayerRef player) {
      return player;
    }
    return e.damager() instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  @ConfigDescription("Blood globes charge your next brew to rise one level, and those potions feed Soul Siphon.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Potions one blood charge raises at levels 1, 2 and 3.", impact = "Higher values raise more of a brew.")
    int[] potionsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Extra Soul Siphon healing while a raised potion runs, at levels 1, 2 and 3.", impact = "Higher values heal more per hit.")
    double[] siphonBonusByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most blood charges you can hold.", impact = "Higher values store more globes for later brews.")
    int maxCharges = 3;
    @ConfigDoc(value = "Most extra healing one hit gives.", impact = "Higher values let big hits heal more.")
    double maxExtraPerHit = 4D;
  }
}
