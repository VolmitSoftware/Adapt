package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.Apothecary;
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
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Taming leading Brewing, second ability: a helpful splash or lingering potion you throw over your pets stays on
 * them. Each kill such a pet makes bursts the potion again from the corpse on you and the pack, up to a few bursts
 * per throw, inside a carry window that opens when the potion lands and never restarts.
 */
public final class SecondPour extends PairAbility<SecondPour.Config> {
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private final Map<UUID, Carry> carried = new ConcurrentHashMap<>();
  private final Map<UUID, Pour> clouds = new ConcurrentHashMap<>();

  public SecondPour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    requires(Apothecary.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 2);
    statLore(v, byLevel(getConfig().burstsByLevel, level), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    for (Carry carry : carried.values()) {
      carry.drip.end();
    }
    carried.clear();
    clouds.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
      return;
    }
    List<LivingRef> touched = new ArrayList<>();
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      if (hit.getValue() > 0D && PetEvents.ownedBy(hit.getKey(), thrower)) {
        touched.add(hit.getKey());
      }
    }
    pour(thrower, e.effects(), touched, null);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower)) {
      return;
    }
    List<LivingRef> touched = new ArrayList<>();
    for (LivingRef hit : e.affected()) {
      if (PetEvents.ownedBy(hit, thrower)) {
        touched.add(hit);
      }
    }
    pour(thrower, cloudEffects(e), touched, e.cloud().uuid());
  }

  /** Puts the potion on every pet it touched, each pet carrying one potion at a time. */
  private void pour(PlayerRef thrower, List<EffectInstance> effects, List<LivingRef> touched, @Nullable UUID cloud) {
    int level = getActiveLevel(thrower);
    long now = AdaptApi.clock().millis();
    if (touched.isEmpty() || level <= 0 || !usable() || !requirementsMet(thrower) || !helpful(effects)) {
      return;
    }
    clouds.values().removeIf((Pour pour) -> pour.until < now);
    Pour pour = cloud == null ? null : clouds.get(cloud);
    if (pour == null) {
      long until = now + getConfig().carryTicks * 50L;
      pour = new Pour(thrower.uuid(), List.copyOf(effects), new AtomicInteger(byLevel(getConfig().burstsByLevel, level)), until);
      if (cloud != null) {
        clouds.put(cloud, pour);
      }
    }
    Rgb color = BrewFx.color(effects);
    int marked = 0;
    for (LivingRef pet : touched) {
      Carry before = carried.get(pet.uuid());
      if (before != null && before.pour == pour) {
        continue;
      }
      if (before != null) {
        retire(pet.uuid(), before);
      }
      FxAttach drip = Fx.attach(this, pet, new FxCue(TamingDeclarations.CUE_SECOND_POUR_CARRY,
          FxArgs.builder().color("color", color).build()), FxKind.AESTHETIC, thrower);
      Carry carry = new Carry(pour, drip);
      carried.put(pet.uuid(), carry);
      pour.carriers.add(pet.uuid());
      long left = Math.max(1L, (pour.until - now) / 50L);
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (carried.get(pet.uuid()) == carry) {
          retire(pet.uuid(), carry);
        }
      }, left);
      if (marked++ < TamingLooks.PET_CAP) {
        mark(pet, color, thrower);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    Carry gone = carried.isEmpty() ? null : carried.get(e.entity().uuid());
    if (gone != null) {
      retire(e.entity().uuid(), gone);
      return;
    }
    LivingRef pet = carried.isEmpty() ? null : PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    Carry carry = pet == null ? null : carried.get(pet.uuid());
    if (owner == null || carry == null || !carry.pour.owner.equals(owner.uuid()) || !PetEvents.petKill(e, owner)
        || getActiveLevel(owner) <= 0) {
      return;
    }
    if (carry.pour.until < AdaptApi.clock().millis()) {
      retire(pet.uuid(), carry);
      return;
    }
    fire(owner, null, e.entity().location(), Mutations.farmed(owner, e.entity()), new Kill(e, carry));
  }

  private record Kill(EntityDeathEvent death, Carry carry) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    PlayerRef owner = use.player();
    if (kill == null) {
      return Outcome.MISSED;
    }
    Pour pour = kill.carry.pour;
    Loc center = kill.death.entity().location();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    double share = byLevel(getConfig().durationShareByLevel, use.level());
    Set<LivingRef> reached = new LinkedHashSet<>();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.isDead() && living != kill.death.entity()
          && (living.uuid().equals(owner.uuid()) || PetEvents.ownedBy(living, owner))
          && living.location().distanceSquared(center) <= radius * radius) {
        reached.add(living);
      }
    }
    if (reached.isEmpty() || pour.bursts.getAndUpdate((int left) -> left > 0 ? left - 1 : left) <= 0) {
      return Outcome.MISSED;
    }
    for (LivingRef living : reached) {
      give(living, pour.effects, share);
    }
    Rgb color = BrewFx.color(pour.effects);
    cue(center.add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_SECOND_POUR, FxArgs.builder().color("color", color)
            .number("radius", radius).flag("mark", false).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.ring(BrewFx.swirl(color), radius * 0.6D, 16, 0.2D)
            .sound(SPLASH_BREAK, 0.5F, 1.3F));
    if (pour.bursts.get() <= 0) {
      for (UUID id : List.copyOf(pour.carriers)) {
        Carry spent = carried.get(id);
        if (spent != null && spent.pour == pour) {
          retire(id, spent);
        }
      }
    }
    return Outcome.QUIET;
  }

  private void give(LivingRef target, List<EffectInstance> effects, double share) {
    for (EffectInstance effect : effects) {
      if (Brews.INSTANT_HEALTH.equals(effect.type())) {
        target.heal(4D * (1 << Math.min(4, effect.amplifier())) * getConfig().instantHealShare);
      } else if (!Brews.instant(effect.type())) {
        int ticks = effect.isInfinite() ? effect.durationTicks() : Math.max(1, (int) Math.round(effect.durationTicks() * share));
        Brews.give(target, EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      }
    }
  }

  /** The faint swirl on a pet the moment the potion lands on it. */
  private void mark(LivingRef pet, Rgb color, PlayerRef owner) {
    cue(pet, new FxCue(TamingDeclarations.CUE_SECOND_POUR, FxArgs.builder().color("color", color).number("radius", 0.5D)
            .flag("mark", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(BrewFx.swirl(color), 6, 0D, pet.height() * 0.6D, 0D, 0.2D, 0D));
  }

  private void retire(UUID pet, Carry carry) {
    if (carried.remove(pet, carry)) {
      carry.drip.end();
    }
  }

  private static boolean helpful(List<EffectInstance> effects) {
    if (effects.isEmpty()) {
      return false;
    }
    for (EffectInstance effect : effects) {
      if (!Brews.beneficial(effect.type())) {
        return false;
      }
    }
    return true;
  }

  private static List<EffectInstance> cloudEffects(AreaEffectCloudApplyEvent e) {
    Map<Id, EffectInstance> effects = new LinkedHashMap<>();
    for (EffectInstance custom : e.customEffects()) {
      effects.put(custom.type(), custom);
    }
    if (e.basePotion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(e.basePotion())) {
        effects.putIfAbsent(base.type(), base);
      }
    }
    return new ArrayList<>(effects.values());
  }

  /** One throw: its effects, the bursts it has left, and the pets that carry it. */
  private static final class Pour {
    private final UUID owner;
    private final List<EffectInstance> effects;
    private final AtomicInteger bursts;
    private final long until;
    private final Set<UUID> carriers = ConcurrentHashMap.newKeySet();

    private Pour(UUID owner, List<EffectInstance> effects, AtomicInteger bursts, long until) {
      this.owner = owner;
      this.effects = effects;
      this.bursts = bursts;
      this.until = until;
    }
  }

  private record Carry(Pour pour, FxAttach drip) {
  }

  @ConfigDescription("Helpful splashes that touch your pets stay on them; each kill they make bursts the potion again on you and the pack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a thrown potion stays on a pet it touched.", impact = "Higher values give the pack longer to land kills.")
    int carryTicks = 600;
    @ConfigDoc(value = "Radius around the corpse a burst reaches you and your pets, at levels 1, 2 and 3, in blocks.", impact = "Higher values reach more of the pack.")
    double[] radiusByLevel = {5D, 6D, 7D};
    @ConfigDoc(value = "Share of the thrown length a burst gives, at levels 1, 2 and 3.", impact = "Higher values make each burst last longer.")
    double[] durationShareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Bursts one throw can make, at levels 1, 2 and 3.", impact = "Higher values let one throw cover more kills.")
    int[] burstsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Share of the thrown Instant Health a burst heals.", impact = "Higher values heal more per burst.")
    double instantHealShare = 0.5D;
  }
}
