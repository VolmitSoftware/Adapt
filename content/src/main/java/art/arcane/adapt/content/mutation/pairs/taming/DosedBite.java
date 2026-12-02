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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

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
  private static final int DOSE_TICKS = 1200;
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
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
    for (EffectInstance effect : dose.effects) {
      victim.addEffect(EffectInstance.of(effect.type(), Math.min(effect.durationTicks(), getConfig().biteTicksCap), effect.amplifier()));
    }
    if (dose.bites <= 1) {
      doses.remove(pet.uuid());
    } else {
      doses.put(pet.uuid(), new Dose(dose.effects, dose.bites - 1));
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
    if (harmful) {
      doses.put(pet.uuid(), new Dose(List.copyOf(effects), byLevel(getConfig().bitesByLevel, use.level())));
    } else {
      int ticks = byLevel(getConfig().helpfulTicksByLevel, use.level());
      for (EffectInstance effect : effects) {
        pet.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      }
    }
    player.inventory().setMainHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
    GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_MUZZLE)
        .forTicks(harmful ? DOSE_TICKS : byLevel(getConfig().helpfulTicksByLevel, use.level())));
    boolean toxic = harmful;
    cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_DOSED_BITE, FxArgs.builder().flag("harmful", toxic)
            .vector("direction", pet.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(toxic ? Particles.WITCH : Particles.HEART, 6, 0.3D));
    return Outcome.INSTANT;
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

  private record Dose(List<EffectInstance> effects, int bites) {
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
