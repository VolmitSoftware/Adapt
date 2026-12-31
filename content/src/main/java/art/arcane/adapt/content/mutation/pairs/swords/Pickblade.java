package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Swords leading Pickaxe, first ability: a pickaxe hit on a creature, with a sword on the hotbar, deals that sword's
 * damage and counts as a sword hit for every Swords adaptation. The pickaxe takes the wear.
 */
public final class Pickblade extends PairAbility<Pickblade.Config> {
  private static final List<String> TIERS = List.of("wooden", "golden", "stone", "copper", "iron", "diamond", "netherite");
  private static final int HOTBAR = 9;

  public Pickblade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
  }

  /** The pickaxe swing that is being turned into a sword hit, and the sword it borrows. */
  private record Swing(EntityDamageByEntityEvent hit, ItemRef sword, ItemRef pickaxe, LivingRef target) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageFactorByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isPickaxe);
    if (combat == null || MeleeContext.overriddenWeapon(e) != null) {
      return;
    }
    ItemRef sword = best(player.inventory(), combat.target());
    if (sword != null) {
      fire(player, combat.target(), combat.target().location(), false, new Swing(e, sword, combat.mainHand(), combat.target()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = swing.hit();
    MeleeContext.overrideWeapon(hit, swing.sword());
    double core = Math.max(0D, hit.damage() - EnchantBoost.damageBonus(swing.pickaxe(), swing.target()));
    double ratio = swordBase(swing.sword()) / pickaxeBase(swing.pickaxe());
    double damage = (core * ratio + EnchantBoost.damageBonus(swing.sword(), swing.target()))
        * byLevel(getConfig().damageFactorByLevel, use.level());
    hit.setDamage(damage);
    addStat(player, "swords.pickblade.hits", 1);
    Loc at = FxAnchors.contact(swing.target(), player.location());
    cue(at, new FxCue(SwordsPairCues.PICKBLADE, FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .burst(Particles.CRIT, 8, 0.3D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 0.7F, Sounds.BLOCK_STONE_HIT, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  /** The hotbar sword that would hit hardest on {@code target}, or null when there is none. */
  private @Nullable ItemRef best(PlayerInventoryRef inventory, LivingRef target) {
    ItemRef best = null;
    double strongest = -1D;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (!SwordsKit.isSword(item)) {
        continue;
      }
      double worth = swordBase(item) + EnchantBoost.damageBonus(item, target);
      if (worth > strongest) {
        strongest = worth;
        best = item;
      }
    }
    return best;
  }

  private double swordBase(ItemRef sword) {
    return tier(sword, getConfig().swordDamageByTier, getConfig().unknownSwordDamage);
  }

  private double pickaxeBase(ItemRef pickaxe) {
    return Math.max(1D, tier(pickaxe, getConfig().pickaxeDamageByTier, getConfig().unknownPickaxeDamage));
  }

  private static double tier(ItemRef item, double[] byTier, double unknown) {
    String path = item.type().path();
    for (int index = 0; index < TIERS.size() && index < byTier.length; index++) {
      if (path.startsWith(TIERS.get(index) + "_")) {
        return byTier[index];
      }
    }
    return unknown;
  }

  @ConfigDescription("A pickaxe hit on a creature deals the hotbar sword's damage and counts as a sword hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the sword's damage and damage enchantments the pickaxe hit deals at levels 1, 2 and 3.", impact = "Higher values make the pickaxe hit as hard as the sword.")
    double[] damageFactorByLevel = {0.85D, 0.95D, 1.0D};
    @ConfigDoc(value = "Sword attack damage by material: wooden, golden, stone, copper, iron, diamond, netherite.", impact = "Higher values make the pickaxe hit harder with that sword.")
    double[] swordDamageByTier = {4D, 4D, 5D, 5D, 6D, 7D, 8D};
    @ConfigDoc(value = "Pickaxe attack damage by material, in the same order as the sword list.", impact = "Higher values make the borrowed sword damage a smaller step up.")
    double[] pickaxeDamageByTier = {2D, 2D, 3D, 3D, 4D, 5D, 6D};
    @ConfigDoc(value = "Attack damage of a sword that is not one of the listed materials.", impact = "Higher values make modded swords hit harder through the pickaxe.")
    double unknownSwordDamage = 6D;
    @ConfigDoc(value = "Attack damage of a pickaxe that is not one of the listed materials.", impact = "Higher values make modded pickaxes gain less from the sword.")
    double unknownPickaxeDamage = 4D;
  }
}
