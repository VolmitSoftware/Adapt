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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Herbalism, third ability: a pet of yours that gets hurt eats a crop from your inventory, and Tame
 * Regeneration heals it twice as much from that hit.
 */
public final class PetRations extends PairAbility<PetRations.Config> {
  private static final List<Id> CROPS = List.of(Id.minecraft("wheat"), Id.minecraft("carrot"), Id.minecraft("potato"),
      Id.minecraft("beetroot"), Id.minecraft("sweet_berries"), Id.minecraft("glow_berries"), Id.minecraft("melon_slice"));
  private final Map<UUID, Long> fedAt = new ConcurrentHashMap<>();

  public PetRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carrot"));
    requires(Alpha.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().petGapMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    fedAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    if (owner == null || e.damager() == owner || getActiveLevel(owner) <= 0 || regeneration(owner) <= 0D
        || !e.entity().location().sameWorld(owner.location())
        || e.entity().location().distanceSquared(owner.location()) > getConfig().reach * getConfig().reach) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = fedAt.get(e.entity().uuid());
    if (last != null && now - last < byLevel(getConfig().petGapMillisByLevel, getActiveLevel(owner))) {
      return;
    }
    fire(owner, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = e == null ? null : (LivingRef) e.entity();
    PlayerRef owner = use.player();
    Id crop = crop(owner);
    double heal = regeneration(owner);
    if (pet == null || crop == null || heal <= 0D) {
      return Outcome.MISSED;
    }
    owner.inventory().removeItem(crop, 1);
    GuardFx.flyIn(AdaptApi.platform().host().items().create(crop, 1), owner.location().add(0, 1, 0), pet);
    long now = System.currentTimeMillis();
    fedAt.put(pet.uuid(), now);
    if (fedAt.size() > 512) {
      fedAt.values().removeIf((Long at) -> now - at > 60_000L);
    }
    pet.heal(heal);
    cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_RATION_HEAL,
            FxArgs.builder().vector("direction", pet.location().direction()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback.burst(Particles.HEART, 3, 0.3D));
    return Outcome.INSTANT;
  }

  private static @Nullable Id crop(PlayerRef owner) {
    for (Id crop : CROPS) {
      if (owner.inventory().contains(crop, 1)) {
        return crop;
      }
    }
    return null;
  }

  private static double regeneration(PlayerRef owner) {
    Alpha alpha = PairAbility.owned(Alpha.ID, Alpha.class);
    int level = alpha == null || !alpha.isEnabled() ? 0 : alpha.getActiveLevel(owner);
    return level <= 0 ? 0D : alpha.getRegeneration(level);
  }

  @ConfigDescription("A hurt pet eats a crop from your inventory and heals Tame Regeneration's amount again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time before the same pet eats again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values feed pets more often.")
    long[] petGapMillisByLevel = {10_000L, 8_000L, 6_000L};
    @ConfigDoc(value = "Farthest a hurt pet can be from you to eat, in blocks.", impact = "Higher values feed pets farther away.")
    double reach = 24D;
  }
}
