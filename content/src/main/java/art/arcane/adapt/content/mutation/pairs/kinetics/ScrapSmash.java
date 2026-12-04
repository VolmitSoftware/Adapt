package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.kinetics.KineticsBreachwright;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Kinetics leading Crafting, first ability: Breachwright can strip a worn armor piece off a mob and break it into parts. */
public final class ScrapSmash extends PairAbility<ScrapSmash.Config> {
  private static final Id CUE_SCRAP = Id.adapt("kinetics/scrap_smash");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  public ScrapSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
    requires(KineticsBreachwright.ID, CraftingDeconstruction.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().yieldByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    LivingRef target = e.target();
    if (p == null || target instanceof PlayerRef || getActiveLevel(p) <= 0
        || KineticsKit.learned(KineticsBreachwright.ID, p) <= 0 || KineticsKit.learned(CraftingDeconstruction.ID, p) <= 0
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, getActiveLevel(p))) {
      return;
    }
    fire(p, target, target.location(), Mutations.farmed(p, target));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    if (target == null || deconstruction == null) {
      return Outcome.MISSED;
    }
    List<EquipmentSlot> worn = new ArrayList<>();
    for (EquipmentSlot slot : ARMOR) {
      if (UnarmedDisarm.droppable(target, slot)) {
        worn.add(slot);
      }
    }
    if (worn.isEmpty()) {
      return Outcome.MISSED;
    }
    EquipmentSlot slot = worn.get(ThreadLocalRandom.current().nextInt(worn.size()));
    ItemRef piece = target.equipment(slot);
    List<ItemRef> parts = deconstruction.getDeconstructionOfferings(piece);
    target.setEquipment(slot, AdaptApi.platform().host().items().empty());
    if (ThrownPort.current().available()) {
      Vec3 fling = target.location().direction().multiply(-0.25D).withY(0.45D);
      ThrownPort.current().throwItem(target, piece, target.location().add(0D, target.height() * 0.6D, 0D), fling,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(30D).gravity(0.06D).lifetimeTicks(16).build());
    }
    double share = byLevel(getConfig().yieldByLevel, use.level());
    Vec3 at = target.location().add(0D, target.height() * 0.5D, 0D).position();
    for (ItemRef part : parts) {
      int amount = (int) Math.floor(part.amount() * share);
      if (amount > 0) {
        target.world().dropItemNaturally(at, part.copyWithAmount(amount));
      }
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_SCRAP, KineticsKit.args(this)
        .vector("direction", target.location().position().subtract(use.player().location().position()).withY(0D))
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 8, 0.4D)
        .sound(Sounds.ENTITY_ITEM_BREAK, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Breachwright strips armor from a mob, a piece can break off and fall apart into part of its materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per smash a piece breaks off at levels 1, 2 and 3.", impact = "Higher values strip armor more often.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.75D};
    @ConfigDoc(value = "Share of the piece's materials dropped at levels 1, 2 and 3.", impact = "Higher values give back more materials.")
    double[] yieldByLevel = {0.25D, 0.4D, 0.5D};
  }
}
