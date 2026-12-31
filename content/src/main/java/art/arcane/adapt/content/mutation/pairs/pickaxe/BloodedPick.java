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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Trag'oul, first ability: above half health, a worn pickaxe drinks 1 health for durability. */
public final class BloodedPick extends PairAbility<BloodedPick.Config> {
  private final Map<UUID, Integer> mined = new ConcurrentHashMap<>();

  public BloodedPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().repairByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    int level = getActiveLevel(player);
    if (level <= 0 || !ItemKinds.isPickaxe(hand) || hand.damage() <= 0 || BonusBreaks.isActive(player) || Mutations.farmed(e.block())) {
      return;
    }
    if (PickaxeSignals.dugOre(e)) {
      fire(player, null, player.location(), false, e);
      return;
    }
    if (player.health() <= player.maxHealth() / 2D) {
      return;
    }
    int count = mined.merge(player.uuid(), 1, Integer::sum);
    if (count >= byLevel(getConfig().blocksByLevel, level)) {
      mined.remove(player.uuid());
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    mined.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    boolean ore = context(BlockBreakEvent.class) != null;
    if (!ItemKinds.isPickaxe(hand) || hand.damage() <= 0 || (!ore && player.health() <= player.maxHealth() / 2D)) {
      return Outcome.MISSED;
    }
    if (!ore) {
      player.setHealth(Math.max(player.maxHealth() / 2D, player.health() - Math.max(0D, getConfig().healthCost)));
    }
    int repaired = byLevel(getConfig().repairByLevel, use.level());
    if (ore) {
      player.setHealth(Math.min(player.maxHealth(), player.health() + byLevel(getConfig().healByLevel, use.level())));
    }
    hand.setDamage(Math.max(0, hand.damage() - Math.max(0, repaired)));
    player.inventory().setMainHand(hand);
    Vec3 grip = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_BLOOD_THREAD, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.5F), 3, grip.x(), grip.y(),
                grip.z(), 0.05D, 0.03D)
            .sound(Id.minecraft("entity.player.hurt_sweet_berry_bush"), 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Natural ore repairs the pick and gives you health back. Between veins a worn pick trades health above half for durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health paid back on mining natural ore with a worn pickaxe.", impact = "Higher values restore health sooner.")
    double[] healByLevel = {0.5D, 1D, 1.5D};
    @ConfigDoc(value = "Blocks mined between drinks at levels 1, 2 and 3.", impact = "Lower values repair more often.")
    int[] blocksByLevel = {16, 12, 8};
    @ConfigDoc(value = "Durability restored per drink at levels 1, 2 and 3.", impact = "Higher values repair more per drink.")
    int[] repairByLevel = {4, 6, 8};
    @ConfigDoc(value = "Health taken per drink.", impact = "Higher values make the trade cost more.")
    double healthCost = 1D;
  }
}
