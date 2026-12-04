package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Pickaxes leading Taming, third ability: each Repair Rhythm repair also heals your nearest hurt pet. */
public final class RhythmMend extends PairAbility<RhythmMend.Config> {
  private final RhythmWatch watch = new RhythmWatch(
      (PlayerRef player, int restored) -> fire(player, null, player.location(), false));

  public RhythmMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(PickaxeSignals.REPAIR_RHYTHM);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().healByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand())
        && PickaxeSignals.anyActive(player, PickaxeSignals.REPAIR_RHYTHM, PickaxeSignals.ETERNAL_PICK)) {
      watch.broke(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef pet = hurtPet(player, getConfig().radius);
    if (pet == null) {
      return Outcome.MISSED;
    }
    pet.setHealth(Math.min(pet.maxHealth(), pet.health() + byLevel(getConfig().healByLevel, use.level())));
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_HEAL_THREAD,
        FxArgs.builder().entity("target", pet.uuid()).build(),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, () -> fx(pet.location().add(0, pet.height(), 0), FxPriority.TRAIL,
            FxKind.AESTHETIC, player).particle(Particles.HEART, 2, 0, 0.2D, 0, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  static @Nullable LivingRef hurtPet(PlayerRef player, double radius) {
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof LivingRef pet) || entity instanceof PlayerRef || !player.uuid().equals(entity.tameOwner())
          || !entity.isValid() || pet.health() >= pet.maxHealth()) {
        continue;
      }
      double distance = entity.location().distanceSquared(player.location());
      if (distance <= bestDistance) {
        best = pet;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Each Repair Rhythm repair also heals your nearest hurt pet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health healed per repair at levels 1, 2 and 3.", impact = "Higher values keep pets topped up.")
    int[] healByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks within which a pet is healed.", impact = "Higher values reach pets farther away.")
    double radius = 16D;
  }
}
