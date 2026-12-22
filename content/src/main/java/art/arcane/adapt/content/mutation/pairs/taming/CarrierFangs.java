package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Brewing, third ability: a pet's bite on a creature carrying a harmful effect you applied spreads that
 * effect to the hostile creatures around it, at the same level and its remaining length. A creature catches the same
 * effect this way once per window, and an effect caught this way does not spread again from bites in that window.
 */
public final class CarrierFangs extends PairAbility<CarrierFangs.Config> {
  private static final Id WITCH_DRINK = Id.minecraft("entity.witch.drink");
  private final Map<UUID, Map<Id, Long>> caught = new ConcurrentHashMap<>();

  public CarrierFangs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(WitchsShelf.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().spreadTargetsByLevel, level), 1);
  }

  @Override
  public void unregister() {
    caught.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0 || (e.entity() instanceof PlayerRef)) {
      return;
    }
    LivingRef bitten = (LivingRef) e.entity();
    List<EffectInstance> carried = carriedBy(owner, bitten);
    if (!carried.isEmpty()) {
      fire(owner, bitten, bitten.location(), false, new Bite(bitten, carried));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    caught.remove(e.entity().uuid());
  }

  private record Bite(LivingRef bitten, List<EffectInstance> effects) {
  }

  /** The harmful lasting effects on {@code bitten} that {@code owner} applied and that did not just arrive by a spread. */
  private List<EffectInstance> carriedBy(PlayerRef owner, LivingRef bitten) {
    List<EffectInstance> carried = new ArrayList<>();
    for (EffectInstance effect : bitten.effects()) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type()) && !effect.isInfinite()
          && owner.uuid().equals(EffectOwners.owner(bitten, effect.type())) && !recent(bitten, effect.type())) {
        carried.add(effect);
      }
    }
    return carried;
  }

  private boolean recent(LivingRef creature, Id effect) {
    Map<Id, Long> at = caught.get(creature.uuid());
    Long when = at == null ? null : at.get(effect);
    return when != null && AdaptApi.clock().millis() - when < getConfig().reinfectMillis;
  }

  @Override
  public Outcome run(BlockUse use) {
    Bite bite = context(Bite.class);
    PlayerRef owner = use.player();
    if (bite == null) {
      return Outcome.MISSED;
    }
    LivingRef bitten = bite.bitten;
    Loc origin = bitten.location();
    double radius = getConfig().spreadRadius;
    List<LivingRef> near = new ArrayList<>();
    for (EntityRef entity : origin.world().nearbyEntities(origin.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && living != bitten && WitchsShelf.hostile(living)
          && living.location().distanceSquared(origin) <= radius * radius && canPVE(owner, living)
          && !isProtectedFriendly(owner, living)) {
        near.add(living);
      }
    }
    near.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(origin)));
    int cap = byLevel(getConfig().spreadTargetsByLevel, use.level());
    int infected = 0;
    boolean sound = true;
    for (LivingRef target : near) {
      if (infected >= cap) {
        break;
      }
      if (infect(owner, bitten, target, bite.effects)) {
        infected++;
        thread(owner, bitten, target, bite.effects, sound);
        sound = false;
      }
    }
    return infected > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  private boolean infect(PlayerRef owner, LivingRef from, LivingRef target, List<EffectInstance> effects) {
    long now = AdaptApi.clock().millis();
    boolean any = false;
    for (EffectInstance effect : effects) {
      EffectInstance current = target.effect(effect.type());
      EffectInstance remaining = from.effect(effect.type());
      if (remaining == null || recent(target, effect.type())
          || (current != null && (current.isInfinite() || (current.amplifier() >= remaining.amplifier()
          && current.durationTicks() >= remaining.durationTicks())))) {
        continue;
      }
      target.addEffect(EffectInstance.of(effect.type(), remaining.durationTicks(), remaining.amplifier()));
      caught.computeIfAbsent(target.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(effect.type(), now);
      EffectOwners.record(target, effect.type(), owner.uuid(), Math.max(0, EffectOwners.chain(from, effect.type())) + 1);
      any = true;
    }
    return any;
  }

  private void thread(PlayerRef owner, LivingRef from, LivingRef to, List<EffectInstance> effects, boolean sound) {
    Rgb color = BrewFx.color(effects);
    Vec3 start = from.location().position().add(0D, from.height() * 0.6D, 0D);
    Vec3 end = to.location().position().add(0D, to.height() * 0.6D, 0D);
    Vec3 span = end.subtract(start);
    cue(from.location().add(0D, from.height() * 0.6D, 0D), new FxCue(TamingDeclarations.CUE_CARRIER_FANGS,
            FxArgs.builder().color("color", color).vector("to", end).flag("sound", sound).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.line(BrewFx.swirl(color), span.x(), span.y(), span.z(), 8);
          if (sound) {
            fallback.sound(WITCH_DRINK, 0.4F, 0.6F);
          }
        });
  }

  @ConfigDescription("Your pets' bites spread your harmful potion effects from the bitten creature to the ones around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most creatures one bite spreads to, at levels 1, 2 and 3.", impact = "Higher values infect more of a crowd per bite.")
    int[] spreadTargetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Radius around the bitten creature a spread reaches, in blocks.", impact = "Higher values reach farther through a crowd.")
    double spreadRadius = 4D;
    @ConfigDoc(value = "Milliseconds before a creature can catch the same effect from a spread again, and before a caught effect spreads on.", impact = "Higher values slow chains through a crowd.")
    long reinfectMillis = 10000L;
  }
}
