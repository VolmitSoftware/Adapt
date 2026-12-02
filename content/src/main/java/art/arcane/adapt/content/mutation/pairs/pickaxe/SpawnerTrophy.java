package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeSilkSpawner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/** Pickaxes leading Hunter, second ability: a spawner broken with a pickaxe also drops its mob's trophy materials. */
public final class SpawnerTrophy extends PairAbility<SpawnerTrophy.Config> {
  public SpawnerTrophy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spawner"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rollsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSilkSpawner.SPAWNER.equals(e.brokenState().type())
        || e.brokenSpawnerType() == null || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e.brokenSpawnerType());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id mob = context(Id.class);
    Loc at = use.at();
    if (mob == null || at == null) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int rolls = byLevel(getConfig().rollsByLevel, use.level());
    for (int roll = 0; roll < rolls; roll++) {
      ItemRef trophy = HunterTrophies.trophyDrop(mob, 1 + random.nextInt(Math.max(1, getConfig().maxPerRoll)));
      if (trophy != null && !trophy.isEmpty()) {
        at.world().dropItemNaturally(at.position(), trophy);
      }
    }
    cue(at, new FxCue(PickaxesDeclarations.CUE_TROPHY_BURST, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback.particle(Particles.VILLAGER_HAPPY, 8, 0, 0.3D, 0, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Spawners broken with a pickaxe also drop the trophy materials of their mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Trophy rolls per spawner at levels 1, 2 and 3.", impact = "Higher values drop more materials.")
    int[] rollsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most items one roll drops.", impact = "Higher values drop bigger stacks.")
    int maxPerRoll = 3;
  }
}
