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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Brewing, first ability: use a potion on your pet to feed it. A harmful potion rides its next bites
 * onto what it attacks; a helpful one stays on the pet for a few minutes.
 */
public final class DosedBite extends PairAbility<DosedBite.Config> {
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id BOTTLE_EMPTY = Id.minecraft("item.bottle.empty");
  private final Map<UUID, Dose> doses = new ConcurrentHashMap<>();

  public DosedBite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bitesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().helpfulTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  public void unregister() {
    for (Dose dose : doses.values()) {
      dose.drip.end();
    }
    doses.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !POTION.equals(player.inventory().mainHand().type())
        || !PetEvents.ownedBy(e.clicked(), player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, (LivingRef) e.clicked(), e.clicked().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || doses.isEmpty()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    Dose dose = pet == null ? null : doses.get(pet.uuid());
    if (dose == null) {
      return;
    }
    LivingRef victim = (LivingRef) e.entity();
    PlayerRef owner = PetEvents.owner(pet);
    for (EffectInstance effect : dose.effects) {
      victim.addEffect(EffectInstance.of(effect.type(), Math.min(effect.durationTicks(), getConfig().biteTicksCap), effect.amplifier())
          .withParticles(true));
      if (owner != null && Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        EffectOwners.record(victim, effect.type(), owner.uuid(), 0);
      }
    }
    if (dose.bites <= 1) {
      doses.remove(pet.uuid());
      dose.drip.end();
    } else {
      doses.put(pet.uuid(), new Dose(dose.effects, dose.bites - 1, dose.drip));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Dose dose = doses.isEmpty() ? null : doses.remove(e.entity().uuid());
    if (dose != null) {
      dose.drip.end();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    LivingRef pet = use.target();
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    List<EffectInstance> effects = effects(held);
    if (e == null || pet == null || effects.isEmpty()) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    boolean harmful = false;
    for (EffectInstance effect : effects) {
      harmful |= AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.HARMFUL;
    }
    Rgb color = BrewFx.color(held);
    if (harmful) {
      Dose before = doses.remove(pet.uuid());
      if (before != null) {
        before.drip.end();
      }
      FxAttach drip = Fx.attach(this, pet, new FxCue(TamingDeclarations.CUE_DOSED_DRIP, FxArgs.builder().color("color", color).build()),
          FxKind.AESTHETIC, player);
      doses.put(pet.uuid(), new Dose(List.copyOf(effects), byLevel(getConfig().bitesByLevel, use.level()), drip));
    } else {
      int ticks = byLevel(getConfig().helpfulTicksByLevel, use.level());
      for (EffectInstance effect : effects) {
        pet.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()).withParticles(true));
      }
    }
    player.inventory().setMainHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
    boolean toxic = harmful;
    cue(mouth(pet), new FxCue(TamingDeclarations.CUE_DOSED_BITE, FxArgs.builder().flag("harmful", toxic).color("color", color)
            .entity("from", player.uuid()).id("species", pet.type()).vector("direction", pet.location().direction()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.particle(BrewFx.swirl(color), 5, 0D, 0D, 0D, 0.1D, 0D)
            .sound(BOTTLE_EMPTY, 0.5F, toxic ? 0.9F : 1.2F));
    return Outcome.INSTANT;
  }

  /** The pet's mouth: just under its eyes, half its width ahead of them along its body. */
  static Loc mouth(LivingRef pet) {
    Vec3 ahead = pet.location().direction().withY(0D);
    Vec3 forward = ahead.lengthSquared() < 1.0E-6D ? Vec3.ZERO : ahead.normalize().multiply(pet.width() * 0.5D);
    return pet.eyeLocation().add(forward.x(), -0.1D, forward.z());
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>(contents.get().customEffects());
    if (contents.get().potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.get().potion()));
    }
    return effects;
  }

  /** The bites left on the pet's harmful dose, 0 when it carries none. */
  int dosedBites(LivingRef pet) {
    Dose dose = doses.get(pet.uuid());
    return dose == null ? 0 : dose.bites;
  }

  private record Dose(List<EffectInstance> effects, int bites, FxAttach drip) {
  }

  @ConfigDescription("Feed your pet a potion: harmful ones ride its bites, helpful ones stay on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bites a harmful potion rides at levels 1, 2 and 3.", impact = "Higher values dose more bites per potion.")
    int[] bitesByLevel = {2, 4, 6};
    @ConfigDoc(value = "Ticks a helpful potion stays on the pet at levels 1, 2 and 3.", impact = "Higher values keep the pet buffed longer.")
    int[] helpfulTicksByLevel = {1200, 2400, 4800};
    @ConfigDoc(value = "Longest effect one dosed bite gives, in ticks.", impact = "Higher values make each dosed bite last longer.")
    int biteTicksCap = 100;
  }
}
