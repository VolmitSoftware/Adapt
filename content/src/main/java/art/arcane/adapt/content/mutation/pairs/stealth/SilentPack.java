package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Taming, first ability: while you are hidden, invisible or sneaking unseen, your pets near you cannot
 * be targeted either, and a pet's first bite on a mob that was not after it lands with Assassinate's multiplier.
 */
public final class SilentPack extends PairAbility<SilentPack.Config> {
  private static final int PET_VEIL_TICKS = 40;

  private final Set<String> bitten = ConcurrentHashMap.newKeySet();

  public SilentPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petRadiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().biteShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    LivingRef pet = e.target();
    PlayerRef owner = pet == null || pet instanceof PlayerRef ? null : StealthKit.online(pet.tameOwner());
    if (owner != null && sharesCover(owner, pet)) {
      e.setCancelled(true);
      StealthFx.veil(pet, PET_VEIL_TICKS);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damager() instanceof PlayerRef || !(e.damager() instanceof LivingRef pet)
        || !(e.entity() instanceof MobRef mob) || e.damage() <= 0D) {
      return;
    }
    PlayerRef owner = StealthKit.online(pet.tameOwner());
    LivingRef watching = mob.target();
    if (owner == null || (watching != null && watching.uuid().equals(pet.uuid())) || !sharesCover(owner, pet)
        || !bitten.add(pet.uuid() + ":" + mob.uuid())) {
      return;
    }
    fire(owner, mob, mob.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().biteShareByLevel, use.level());
    e.setDamage(e.damage() * (1D + ((getConfig().assassinateMultiplier - 1D) * share)));
    cue(e.entity().location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("assassinate"), FxArgs.builder()
        .vector("direction", use.player().eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 8, 0.3D)
        .burst(Particles.SMOKE, 4, 0.2D));
    if (bitten.size() > getConfig().maxRememberedBites) {
      bitten.clear();
    }
    return Outcome.INSTANT;
  }

  private boolean sharesCover(PlayerRef owner, EntityRef pet) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !hidden(owner)) {
      return false;
    }
    double radius = byLevel(getConfig().petRadiusByLevel, level);
    return pet.location().sameWorld(owner.location()) && pet.location().distanceSquared(owner.location()) <= radius * radius;
  }

  private static boolean hidden(PlayerRef owner) {
    if (StealthFx.veiled(owner) || owner.isInvisible()) {
      return true;
    }
    @Nullable StealthCore core = StealthKit.core();
    return owner.isSneaking() && core != null && core.isCurrentlyUndetected(owner);
  }

  @Override
  public void unregister() {
    bitten.clear();
    super.unregister();
  }

  @ConfigDescription("While you are hidden your pets near you are hidden too, and their first bite is an Assassinate.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the pets that share your cover at levels 1, 2 and 3.", impact = "Higher values hide pets farther from you.")
    double[] petRadiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of Assassinate's multiplier a pet's first bite gets at levels 1, 2 and 3.", impact = "Higher values make the opening bite hit harder.")
    double[] biteShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Assassinate's damage multiplier the bites borrow.", impact = "Higher values make every opening bite hit harder.")
    double assassinateMultiplier = 2D;
    @ConfigDoc(value = "Pet and mob pairs remembered as already bitten before the record is cleared.", impact = "Bounds memory; lower values may let a long fight open twice.")
    int maxRememberedBites = 4096;
  }
}
