package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftReceipt;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Excavation, second ability: crafts with sand, clay or mud can hand one unit back. */
public final class ClayThrift extends PairAbility<ClayThrift.Config> {
  public ClayThrift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!Refunds.takes(e) || getActiveLevel(player) <= 0) {
      return;
    }
    SkillCrafting.afterCraft(e, receipt -> fire(player, null, player.location(), false, receipt));
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftReceipt receipt = context(CraftReceipt.class);
    if (receipt == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<Id> soft = new ArrayList<>();
    for (Id type : receipt.ingredients()) {
      if (receipt.available(type) && type.isMinecraft() && getConfig().softMaterials.contains(type.path())
          && !Refunds.reversible(receipt.result(), type)) {
        soft.add(type);
      }
    }
    if (soft.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id chosen = soft.get(ThreadLocalRandom.current().nextInt(soft.size()));
    if (!receipt.claim(chosen)) {
      return Outcome.MISSED;
    }
    Refunds.give(player, chosen, 1);
    Loc chest = player.location().add(0, 1, 0);
    cue(chest, new FxCue(CraftingPairCues.CLAY_THRIFT, FxArgs.builder().vector("slot", Refunds.bench(player).position()
            .subtract(chest.position())).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 3, 0, 0.2D, 0, 0.25D, 0.15D)
            .sound(Sounds.BLOCK_SAND_STEP, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crafts that use sand, clay or mud can hand back one unit, even on single material recipes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per craft to hand back a unit at levels 1, 2 and 3.", impact = "Higher values refund soft ground more often.")
    double[] chanceByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Item ids, without the minecraft prefix, that count as soft ground materials.", impact = "Adding ids lets more recipes refund.")
    List<String> softMaterials = new ArrayList<>(List.of("sand", "red_sand", "clay", "clay_ball", "mud", "packed_mud",
        "gravel", "soul_sand", "soul_soil"));
  }
}
