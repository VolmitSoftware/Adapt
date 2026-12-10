package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Seaborne leading Pickaxe, third ability: a thrown trident that hits an ore mines it and brings the drop back. */
public final class ProspectorsTrident extends PairAbility<ProspectorsTrident.Config> {
  private static final Id AIR = Id.minecraft("air");

  public ProspectorsTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().returnTicks * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    BlockRef block = e.hitBlock();
    if (player == null || block == null || !ItemKinds.isOre(block.state()) || getActiveLevel(player) <= 0
        || getActiveBlockBreakLevel(player, block.location()) <= 0 || pickaxe(player, block) == null) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    BlockRef block = e == null ? null : e.hitBlock();
    ItemRef pickaxe = block == null ? null : pickaxe(player, block);
    if (pickaxe == null) {
      return Outcome.MISSED;
    }
    Id ore = block.type();
    List<ItemRef> drops = new ArrayList<>(block.drops(pickaxe, player));
    if (SeaborneKit.level(player, PickaxeAutosmelt.ID) > 0) {
      Id ingot = PickaxeAutosmelt.getIngotFor(ore);
      if (ingot != null) {
        drops.replaceAll((ItemRef drop) -> drop.type().path().startsWith("raw_") ? drop.copyAs(ingot) : drop);
      }
    }
    cue(block.center(), new FxCue(SeaborneDeclarations.Cues.ORE_STRIKE, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 10, 0D, 0D, 0D, 0.4D, 0.1D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.9F, 1.1F));
    if (!BreakWavePort.current().available() || !BreakWavePort.current().start(player, List.of(block),
        new BreakWaveSpec(1, 4, (BlockRef cracked) -> crack(player, cracked, drops), null))) {
      crack(player, block, drops);
    }
    return Outcome.INSTANT;
  }

  /** Breaks the ore and sends its drops back; the wave calls it only while the struck ore is still there. */
  private void crack(PlayerRef player, BlockRef block, List<ItemRef> drops) {
    block.setType(AIR, true);
    if (!AdaptApi.scheduler().runEntity(player, () -> deliver(player, drops), getConfig().returnTicks)) {
      deliver(player, drops);
    }
  }

  private static void deliver(PlayerRef player, List<ItemRef> drops) {
    if (!player.isOnline()) {
      return;
    }
    for (ItemRef drop : drops) {
      for (ItemRef left : player.inventory().addItem(drop)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
  }

  private static ItemRef pickaxe(PlayerRef player, BlockRef block) {
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && ItemKinds.isPickaxe(item) && block.isPreferredTool(item)) {
        return item;
      }
    }
    return null;
  }

  @ConfigDescription("A thrown trident that hits an ore breaks it as your pickaxe would, with Autosmelt, and brings the drop back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the hit before the drop reaches your inventory.", impact = "Higher values make the trident's return take longer.")
    int returnTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 10_000L, 6_000L};
    }
  }
}
