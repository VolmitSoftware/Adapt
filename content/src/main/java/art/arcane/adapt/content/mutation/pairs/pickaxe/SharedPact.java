package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxePact;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/** Pickaxes leading Swords, second ability: Unbreakable Pact also guards your sword, which can stop at 1 durability. */
public final class SharedPact extends PairAbility<SharedPact.Config> {
  public SharedPact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(PickaxeSignals.UNBREAKABLE_PACT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (!ItemKinds.isSword(item) || item.maxDamage() <= 1 || item.damage() + e.damage() < item.maxDamage()
        || getActiveLevel(player) <= 0
        || !PickaxeSignals.anyActive(player, PickaxeSignals.UNBREAKABLE_PACT, PickaxeSignals.ETERNAL_PICK)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())
        || !PickaxePact.spare(e)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_SHARED_PACT, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 3, hand.x(), hand.y(), hand.z(), 0.1D, 0.05D)
            .sound(Sounds.BLOCK_ANVIL_PLACE, 0.4F, 1.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Unbreakable Pact also guards your sword: a hit that would break it can stop at 1 durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the pact holds the sword at levels 1, 2 and 3.", impact = "Higher values save the sword more often.")
    double[] chanceByLevel = {0.5D, 0.75D, 1D};
  }
}
