package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Pickaxe, first ability: fishing deep underground can bring up ores, smelted by Autosmelt. */
public final class DeepLine extends PairAbility<DeepLine.Config> {
  private static final List<Id> ORES = List.of(Id.minecraft("raw_iron"), Id.minecraft("raw_iron"), Id.minecraft("raw_iron"),
      Id.minecraft("raw_copper"), Id.minecraft("raw_copper"), Id.minecraft("raw_copper"), Id.minecraft("raw_gold"),
      Id.minecraft("raw_gold"), Id.minecraft("lapis_lazuli"), Id.minecraft("lapis_lazuli"), Id.minecraft("diamond"));
  private static final Map<Id, Id> SMELTED = Map.of(Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"), Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"));

  public DeepLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_gold"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().oreShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || e.hook().location().y() >= getConfig().belowY || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hook().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (ThreadLocalRandom.current().nextDouble() >= getConfig().bonusChance * byLevel(getConfig().oreShareByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id ore = ORES.get(ThreadLocalRandom.current().nextInt(ORES.size()));
    if (SMELTED.containsKey(ore) && SeaborneKit.level(player, PickaxeAutosmelt.ID) > 0) {
      ore = SMELTED.get(ore);
    }
    SeaborneKit.giveCatch(player, SeaborneKit.item(ore, 1));
    AxeFidelity.cue(this, use.at() == null ? player.location() : use.at(), SeaborneDeclarations.Cues.CATCH_FLY,
        FxArgs.builder().integer("kind", 1).entity("target", player.uuid()).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 0.5D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.CRIT, 8, 0D, 0.3D, 0D, 0.3D, 0.05D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.7F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Fishing below Y 0, catches can bring up raw iron, gold or copper, lapis, or rarely a diamond; Autosmelt smelts the raw ores.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a bonus roll on each deep catch, as Fisher's Fantasy rolls it.", impact = "Higher values give more bonus rolls.")
    double bonusChance = 0.5D;
    @ConfigDoc(value = "Share of bonus rolls that come up as ore at levels 1, 2 and 3.", impact = "Higher values give more ore.")
    double[] oreShareByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Height the bobber must be below for ore to bite.", impact = "Higher values let shallower fishing pull up ore.")
    double belowY = 0D;
  }
}
