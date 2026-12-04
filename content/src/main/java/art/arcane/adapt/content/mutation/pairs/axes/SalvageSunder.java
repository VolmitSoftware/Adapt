package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Axes leading Crafting, first ability: an axe hit on a mob at the Sunder cap can knock a piece of armor off it. */
public final class SalvageSunder extends PairAbility<SalvageSunder.Config> {
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};

  public SalvageSunder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || hit.target() instanceof PlayerRef) {
      return;
    }
    PlayerRef player = hit.attacker();
    LivingRef target = hit.target();
    int cap = AxesKit.sunderCap(player);
    if (cap <= 0 || AxesKit.sunderStacks(player, target) < cap || worn(target).isEmpty()) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<EquipmentSlot> worn = worn(target);
    if (worn.isEmpty()) {
      return Outcome.MISSED;
    }
    EquipmentSlot slot = worn.get(ThreadLocalRandom.current().nextInt(worn.size()));
    ItemRef piece = target.equipment(slot).copy();
    target.setEquipment(slot, AdaptApi.platform().host().items().empty());
    Vec3 at = target.location().position().add(0D, target.height() * 0.5D, 0D);
    ThrownPort thrown = ThrownPort.current();
    if (thrown.available()) {
      double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2D);
      thrown.throwItem(target, piece, target.location().add(0D, target.height() * 0.6D, 0D),
          new Vec3(Math.cos(angle) * 0.25D, 0.35D, Math.sin(angle) * 0.25D),
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(30D).gravity(0.06D).lifetimeTicks(30)
              .onHit((ThrownHit hit) -> hit.thrown().remove()).build());
    }
    for (ItemRef part : salvage(piece)) {
      target.world().dropItemNaturally(at, part);
    }
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_SALVAGE_POP, FxArgs.builder()
        .vector("direction", AxeThrow.hitDirection(use.player(), target)).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(),
        (FxEmitter fallback) -> fallback
            .burst(Particles.CRIT, 10, 0.4D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.7F, 0.8F));
    return Outcome.INSTANT;
  }

  private static List<ItemRef> salvage(ItemRef piece) {
    CraftingDeconstruction deconstruction = owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    List<ItemRef> parts = deconstruction == null || !deconstruction.isEnabled() ? List.of()
        : deconstruction.getDeconstructionOfferings(piece);
    return parts.isEmpty() ? List.of(piece) : parts;
  }

  private static List<EquipmentSlot> worn(LivingRef target) {
    List<EquipmentSlot> worn = new ArrayList<>(4);
    for (EquipmentSlot slot : ARMOR) {
      if (UnarmedDisarm.droppable(target, slot)) {
        worn.add(slot);
      }
    }
    return worn;
  }

  @ConfigDescription("Axe hits on a mob at the Sunder cap can knock a piece of its armor off as materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a hit at the Sunder cap knocks a piece off, at levels 1, 2 and 3.", impact = "Higher values strip armored mobs faster.")
    double[] chanceByLevel = {0.25D, 0.40D, 0.55D};
  }
}
