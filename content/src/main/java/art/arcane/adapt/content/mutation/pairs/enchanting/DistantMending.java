package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Enchanting leading Ranged, second ability: experience from a long bow kill goes to your bow's Mending first. */
public final class DistantMending extends PairAbility<DistantMending.Config> {
  private static final Id MENDING = Id.minecraft("mending");

  public DistantMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairMultiplierByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || e.droppedExp() <= 0 || getActiveLevel(killer) <= 0
        || !(e.directDamager() instanceof ProjectileRef arrow) || !killer.uuid().equals(arrow.shooterId())
        || mendingHand(killer) == null) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    PlayerRef player = use.player();
    Hand hand = mendingHand(player);
    if (e == null || hand == null) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (player.location().position().distanceSquared(e.entity().location().position()) < range * range) {
      return Outcome.MISSED;
    }
    ItemRef bow = player.inventory().hand(hand).copy();
    double perExperience = getConfig().repairPerExperience * byLevel(getConfig().repairMultiplierByLevel, use.level());
    int repaired = (int) Math.min(bow.damage(), Math.floor(e.droppedExp() * perExperience));
    if (repaired <= 0) {
      return Outcome.MISSED;
    }
    int spent = Math.min(e.droppedExp(), (int) Math.ceil(repaired / perExperience));
    bow.setDamage(bow.damage() - repaired);
    player.inventory().setHand(hand, bow);
    e.setDroppedExp(e.droppedExp() - spent);
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_FEED, e.entity().location().add(0, 0.5D, 0), player, hand, AdaptParticles.XP_GLINT,
        AdaptParticles.XP_GLINT, null, EnchantingCues.FEED_LIFT, EnchantingPairKit.NO_EXTRA,
        (FxEmitter fx) -> fx
            .particle(Particles.HAPPY_VILLAGER, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  private static @Nullable Hand mendingHand(PlayerRef player) {
    for (Hand hand : Hand.values()) {
      ItemRef held = player.inventory().hand(hand);
      if (ItemKinds.isRanged(held) && held.damage() > 0 && held.enchantmentLevel(MENDING) > 0) {
        return hand;
      }
    }
    return null;
  }

  @ConfigDescription("Experience from a long range bow kill repairs your bow's Mending first, at a better rate.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability one point of experience repairs before the level multiplier, as vanilla Mending does.", impact = "Higher values repair more.")
    double repairPerExperience = 2D;
    @ConfigDoc(value = "Repair multiplier at levels 1, 2 and 3.", impact = "Higher values repair more.")
    double[] repairMultiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks a kill must be from you at levels 1, 2 and 3.", impact = "Lower values count closer kills.")
    double[] rangeByLevel = {16D, 12D, 8D};
  }
}
