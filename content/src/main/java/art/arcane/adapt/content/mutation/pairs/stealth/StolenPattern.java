package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftReceipt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Crafting, third ability: an unseen hit on a pillager, vindicator or piglin can lift the pattern of its
 * weapon. Your next craft of that weapon gives back part of its ingredients. The pattern does not also roll Masterwork,
 * which has no hook for a second roll.
 */
public final class StolenPattern extends PairAbility<StolenPattern.Config> {
  private static final Set<String> RAIDERS = Set.of("pillager", "vindicator", "piglin", "piglin_brute");

  private final Map<UUID, Set<Id>> patterns = new ConcurrentHashMap<>();

  public StolenPattern(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("paper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().savedByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || !RAIDERS.contains(mob.type().path())
        || !WeaponParts.weapon(mob.equipment(EquipmentSlot.MAIN_HAND).type())
        || !StealthKit.unseenBy(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob), mob.equipment(EquipmentSlot.MAIN_HAND).type());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    Set<Id> known = patterns.get(player.uuid());
    if (known == null || e.currentItem() == null || !known.contains(e.currentItem().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    SkillCrafting.afterCraft(e, receipt -> saveParts(player, receipt));
  }

  private void saveParts(PlayerRef player, CraftReceipt receipt) {
    Set<Id> known = patterns.get(player.uuid());
    int level = getActiveLevel(player);
    if (known == null || level <= 0 || !known.contains(receipt.result())) {
      return;
    }
    boolean spent = false;
    for (ItemRef part : WeaponParts.share(receipt.result(), byLevel(getConfig().savedByLevel, level))) {
      int amount = 0;
      while (amount < part.amount() && receipt.claim(part.type())) {
        amount++;
      }
      if (amount == 0) {
        continue;
      }
      spent = true;
      for (ItemRef left : player.inventory().addItem(part.copyWithAmount(amount))) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    if (!spent) {
      return;
    }
    known.remove(receipt.result());
    fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.2F, 1.18F);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    patterns.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id weapon = context(Id.class);
    LivingRef mob = use.target();
    if (weapon == null || mob == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Set<Id> known = patterns.computeIfAbsent(use.player().uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    if (!known.add(weapon)) {
      return Outcome.MISSED;
    }
    fx(use.player().location(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).only(use.player())
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.2F, 0.83F);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    patterns.clear();
    super.unregister();
  }

  @ConfigDescription("An unseen hit on a raider or piglin can lift its weapon's pattern, so your next craft of it costs less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an unseen hit lifts the pattern at levels 1, 2 and 3.", impact = "Higher values lift patterns more often.")
    double[] chanceByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Share of the weapon's ingredients given back on the next craft at levels 1, 2 and 3.", impact = "Higher values save more materials.")
    double[] savedByLevel = {0.25D, 0.35D, 0.5D};
  }
}
