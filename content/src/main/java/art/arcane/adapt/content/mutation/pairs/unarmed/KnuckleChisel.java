package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Pickaxe, first ability: a bare-hand punch on an ore can chisel ore off it as Ore Chisel does; from
 * level 2 iron, gold and copper come out smelted.
 */
public final class KnuckleChisel extends PairAbility<KnuckleChisel.Config> {
  private static final Set<String> SMELTED = Set.of("raw_iron", "raw_gold", "raw_copper");

  public KnuckleChisel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceShareByLevel, level) * getConfig().chiselChance, 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !ItemKinds.isOre(block.state()) || PickaxeChisel.getDropFor(block.type()) == null) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), block);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    if (block == null || !canBlockBreak(player, block.location())) {
      return Outcome.MISSED;
    }
    ItemRef drop = PickaxeChisel.getDropFor(block.type());
    ItemRef hand = player.inventory().mainHand();
    if (drop == null || !PickaxeChisel.admits(player, block, hand)) {
      return Outcome.MISSED;
    }
    boolean hot = use.level() >= getConfig().smeltLevel && SMELTED.contains(drop.type().path());
    cue(block.center(), new FxCue(UnarmedDeclarations.cue("chisel_chip"), FxArgs.builder()
            .color("color", hot ? new Rgb(255, 138, 40) : new Rgb(168, 168, 168)).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(block.state()), 6, 0.2D, 0.2D, 0.2D, 0.05D, 0D)
            .sound(Sounds.BLOCK_STONE_HIT, 0.8F, 1.4F));
    if (ThreadLocalRandom.current().nextDouble()
        >= byLevel(getConfig().chanceShareByLevel, use.level()) * getConfig().chiselChance) {
      PickaxeChisel.crack(player, block, hand);
      return Outcome.INSTANT;
    }
    if (use.level() >= getConfig().smeltLevel && SMELTED.contains(drop.type().path())) {
      Id ingot = PickaxeAutosmelt.getIngotFor(block.type());
      if (ingot != null) {
        drop = AdaptApi.platform().host().items().create(ingot, 1);
      }
    }
    block.world().dropItemNaturally(block.center().position(), drop);
    PickaxeChisel.crack(player, block, hand);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A bare-hand punch on an ore can chisel ore off it as Ore Chisel does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Ore Chisel's chance a punch has at levels 1, 2 and 3.", impact = "Higher values chisel more often.")
    double[] chanceShareByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Ore Chisel's chance at its top level, which the share scales.", impact = "Match it to Ore Chisel's top chance.")
    double chiselChance = 0.29D;
    @ConfigDoc(value = "Level from which iron, gold and copper come out as ingots.", impact = "Lower values smelt sooner.")
    int smeltLevel = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{1500L, 1500L, 1500L};
    }
  }
}
