package art.arcane.adapt.content.adaptation.enchanting.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingTomeRebinding;
import art.arcane.adapt.content.adaptation.enchanting.SoulDropsEvent;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Soul Link, Echo of Knowledge and Curse Cleansing fused: gear linked at an anvil survives death, collected XP charges
 * it until one of its enchantments rises a level, and it loses its curses when linked and as it grows. An enchantment
 * it grew to its vanilla maximum can ascend one level past it at an enchanting table; that level holds only while the
 * player carrying the item has this upgrade.
 */
public class Soulforged extends SkillUpgrade<Soulforged.Config> {
  public static final Id ID = Id.adapt("enchanting/upgrade/soulforged");

  private final EnchantingSoulVault vault = new EnchantingSoulVault(this, new EnchantingSoulVault.Feedback() {
    @Override
    public void refused(Loc at) {
      FxPresets.failFizzle(Soulforged.this, at);
    }

    @Override
    public void linked(PlayerRef p) {
      cue(p, MutationCue.WORK);
      glow(p);
    }

    @Override
    public void saved(PlayerRef p) {
      addStat(p, "enchanting.soulforged.items-saved", 1);
    }

    @Override
    public void returned(PlayerRef p) {
      cue(p, MutationCue.BOON);
      glow(p);
    }
  });

  private static final Id ENCHANTING_TABLE = Id.minecraft("enchanting_table");
  private static final int GLOW_PACK_TICKS = 10;

  public Soulforged() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("totem_of_undying"));
    pulseOwners(() -> Math.max(250L, getConfig().settleIntervalMillis), () -> true,
        (UUID ignored) -> true, this::settleInventory);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", getSaveCost(level), 1);
    statLore(v, Format.f(getChargeRate(level), 1), 2);
    statLore(v, Math.max(1, getConfig().chargeThreshold), 6);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getRelinkCooldownMillis(level), 1), 3);
    if (getConfig().ascension) {
      statLore(v, getAscensions(level), 4);
      statLore(v, TextFormat.YELLOW, "* ", getAscensionCost(level), 5);
    }
  }

  @Override
  public void unregister() {
    vault.clear();
    EnchantingAscension.unhook();
    EnchantingScripts.unhook();
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.LEFT_CLICK_BLOCK && e.hand() == Hand.MAIN_HAND) {
      if (e.player().isSneaking() && ascend(e.player(), e.clickedBlock(), getActiveLevel(e.player()))) {
        e.setCancelled(true);
      }
      return;
    }
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    BlockRef block = e.clickedBlock();
    if (!p.isSneaking() || block == null || !EnchantingTomeRebinding.isAnvilTarget(block.type()) || e.useBlock() == UseResult.DENY) {
      return;
    }

    if (link(p, block, getActiveLevel(p))) {
      e.setCancelled(true);
    }
  }

  private boolean link(PlayerRef p, BlockRef block, int level) {
    if (level <= 0 || !EnchantingSoulVault.isEnchanted(p.inventory().mainHand())) {
      return false;
    }

    if (!vault.link(p, block.location().add(0.5D, 1.0D, 0.5D), getRelinkCooldownMillis(level), () -> true)) {
      return true;
    }

    ItemRef linked = p.inventory().mainHand();
    if (EnchantingCurseCleansing.hasStrippableCurse(linked)) {
      int curses = EnchantingCurseCleansing.countCurses(linked);
      p.inventory().setMainHand(EnchantingCurseCleansing.stripCurses(linked));
      shed(p, curses);
    }
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(SoulDropsEvent dropsEvent) {
    PlayerDeathEvent e = dropsEvent.death();

    PlayerRef p = e.player();
    int level = getActiveDeathLevel(p);
    if (level > 0) {
      vault.capture(e, p, getSaveCost(level), 0);
    }
    List<ItemRef> drops = e.drops();
    for (int index = 0; index < drops.size(); index++) {
      ItemRef drop = drops.get(index);
      ItemRef dormant = drop.copy();
      boolean slept = EnchantingAscension.hasAscension(drop) && EnchantingAscension.settle(dormant, false);
      slept |= EnchantingScripts.sleep(dormant);
      if (slept) {
        drops.set(index, dormant);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    ItemEntityRef dropped = e.itemDrop();
    ItemRef item = dropped.item();
    ItemRef dormant = item.copy();
    boolean slept = EnchantingAscension.hasAscension(item) && EnchantingAscension.settle(dormant, false);
    slept |= EnchantingScripts.sleep(dormant);
    if (slept) {
      dropped.setItem(dormant);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    InventoryRef top = e.player().openMenuInventory();
    if (top != null) {
      settle(top, 0);
      EnchantingScripts.sleep(top);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareResultEvent e) {
    ItemRef result = e.result();
    if (result == null || result.isEmpty()) {
      return;
    }
    ItemRef settled = result.copy();
    boolean grindstone = e.kind() == InventoryKind.GRINDSTONE;
    boolean changed = grindstone ? EnchantingAscension.strip(settled) : EnchantingAscension.clampForeign(settled);
    changed |= grindstone ? EnchantingScripts.strip(settled) : EnchantingScripts.sleep(settled);
    if (changed) {
      e.setResult(settled);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent e) {
    vault.restorePending(e.player(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef p = e.player();
    settleInventory(p);
    AdaptApi.scheduler().runEntity(p, () -> vault.restorePending(p, false), 20);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    vault.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    charge(e.player(), e.amount());
  }

  /** Charges the player's linked gear with {@code points} of collected experience, as picking up orbs does. */
  public void charge(PlayerRef player, int points) {
    if (points <= 0) {
      return;
    }

    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }

    int slot = vault.linkedSlot(player);
    if (slot < 0) {
      return;
    }

    ItemRef linked = player.inventory().item(slot);
    int curses = EnchantingCurseCleansing.hasStrippableCurse(linked) ? EnchantingCurseCleansing.countCurses(linked) : 0;
    ItemRef grown = curses > 0 ? EnchantingCurseCleansing.stripCurses(linked) : linked.copy();
    int gain = Math.max(1, (int) Math.round(points * getChargeRate(level)));
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(grown, gain, Math.max(1, getConfig().chargeThreshold));
    if (!charge.changed() && curses <= 0) {
      return;
    }

    if (charge.upgraded() != null) {
      EnchantingAscension.markGrown(grown, charge.upgraded());
    }
    player.inventory().setItem(slot, grown);
    if (curses > 0) {
      shed(player, curses);
    }
    if (charge.upgraded() != null) {
      addStat(player, "enchanting.soulforged.levels-grown", 1);
      EnchantingEchoes.announce(player, charge.upgraded());
      cue(player, MutationCue.BOON);
      glow(player);
    }
  }

  /**
   * Ascends {@code enchantment} on {@code item} in place when it sits at its vanilla maximum, is on the ascendable list,
   * has no script entry and the item is under the ascension cap for {@code holder}'s level. Costs nothing and needs no
   * link; the caller pays and writes the item back.
   */
  public boolean ascendCapped(PlayerRef holder, ItemRef item, Id enchantment) {
    int level = getConfig().ascension ? getActiveLevel(holder) : 0;
    if (level <= 0 || item == null || item.isEmpty() || !getConfig().ascendable.contains(enchantment.toString())) {
      return false;
    }
    int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
    Set<Id> done = EnchantingAscension.ascended(item);
    if (max <= 1 || item.enchantmentLevel(enchantment) != max || done.contains(enchantment)
        || done.size() >= getAscensions(level) || EnchantingScripts.scripted(item).contains(enchantment)) {
      return false;
    }
    EnchantingAscension.ascend(item, enchantment);
    return true;
  }

  private boolean ascend(PlayerRef p, BlockRef block, int level) {
    if (!getConfig().ascension || block == null || !block.type().equals(ENCHANTING_TABLE)) {
      return false;
    }
    ItemRef held = p.inventory().mainHand();
    if (level <= 0 || !vault.isLinked(p, held)) {
      return false;
    }
    Id enchant = EnchantingAscension.ascended(held).size() < getAscensions(level)
        ? EnchantingAscension.candidate(held, getConfig().ascendable) : null;
    if (enchant == null) {
      HudStatus.show(p, TextFormat.RED + Text.key("adapt.upgrade.enchanting.soulforged.nothing_ascends").resolve());
      return false;
    }
    int cost = getAscensionCost(level);
    if (p.level() < cost) {
      HudStatus.show(p, TextFormat.RED + Text.key("adapt.upgrade.enchanting.soulforged.ascend_levels").withMarkup("levels", String.valueOf(cost)).resolve());
      FxPresets.failFizzle(this, block.location().add(0.5D, 1.0D, 0.5D));
      return true;
    }
    if (!payExperienceCost(p, "experience-levels", cost, () -> EnchantingBooks.spendLevels(p, cost))) {
      return true;
    }
    ItemRef ascended = held.copy();
    EnchantingAscension.ascend(ascended, enchant);
    p.inventory().setMainHand(ascended);
    addStat(p, "enchanting.soulforged.ascensions", 1);
    HudStatus.show(p, TextFormat.LIGHT_PURPLE + Text.key("adapt.upgrade.enchanting.soulforged.ascended").resolve() + " "
        + EnchantingBooks.name(enchant));
    cue(p, MutationCue.BOON);
    glow(p);
    return true;
  }

  /**
   * Wakes ascended gear for a player holding this upgrade at a level that allows as many ascensions as the item has,
   * and puts it to sleep for everyone else.
   */
  void settleInventory(PlayerRef p) {
    int level = getConfig().ascension ? getActiveLevel(p) : 0;
    settle(p.inventory(), level > 0 ? getAscensions(level) : 0);
    EnchantingScripts.settle(p);
  }

  /** Puts every ascended item in {@code inventory} to sleep, for when nothing is left to keep it awake. */
  public static void sleep(InventoryRef inventory) {
    settle(inventory, 0);
  }

  private static void settle(InventoryRef inventory, int ascensions) {
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (EnchantingAscension.hasAscension(item)) {
        ItemRef settled = item.copy();
        boolean awake = EnchantingAscension.ascended(item).size() <= ascensions;
        if (EnchantingAscension.settle(settled, awake)) {
          inventory.setItem(slot, settled);
        }
      }
    }
  }

  private void shed(PlayerRef p, int curses) {
    addStat(p, "enchanting.soulforged.curses-shed", curses);
    EnchantingCues.play(this, p.eyeLocation(), EnchantingDeclarations.CUE_SOULFORGED_SHED, EnchantingCues.facing(p), FxPriority.TRANSITION, p,
        (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 8, 0.35D)
            .particle(Particles.END_ROD, 4, 0, 0.3D, 0, 0.2D, 0.03D));
  }

  /** A small ink curl round the held item the upgrade just acted on; the plain ring stays at the hand too. */
  private void glow(PlayerRef p) {
    Loc hand = FxAnchors.hand(p, Hand.MAIN_HAND);
    EnchantingCues.play(this, hand, EnchantingDeclarations.CUE_SOULFORGED_AWAKE, FxArgs.EMPTY, FxPriority.TRANSITION, p,
        (FxEmitter fx) -> {
          TradeLooks.glyphsRig(this, hand, 0.3D, 0.25D, 0.2D, false, 10, SkillMaterial.ENCHANTING_INK, FxKind.AESTHETIC, p);
          fx.particle(Particles.ENCHANT, 4, 0, 0, 0, 0.15D, 0.03D);
        });
    PackScene ring = PackScene.open(this, hand, 48D, GLOW_PACK_TICKS + 12, FxKind.AESTHETIC, p, 1D);
    if (ring != null) {
      ring.part(PackLook.GLYPH_RING, SkillMaterial.ENCHANTING_INK, Vec3.ZERO, new Vec3(0.6D, 0.6D, 0.6D), Quat.IDENTITY, 0D);
      ring.show();
      ring.later(GLOW_PACK_TICKS, () -> ring.end(4, 1D));
    }
  }

  int getSaveCost(int level) {
    return Math.max(getConfig().minimumSaveCost, (int) Math.round(getConfig().saveCostBase - (level * getConfig().saveCostReductionPerLevel)));
  }

  double getChargeRate(int level) {
    return getConfig().chargeRateBase + (level * getConfig().chargeRatePerLevel);
  }

  int getAscensions(int level) {
    return Math.max(0, (int) Math.floor(getConfig().ascensionsBase + (level * getConfig().ascensionsPerLevel)));
  }

  int getAscensionCost(int level) {
    return Math.max(0, (int) Math.round(getConfig().ascensionCostBase - (level * getConfig().ascensionCostReductionPerLevel)));
  }

  long getRelinkCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumRelinkCooldownMillis,
        getConfig().relinkCooldownMillisBase - (level * getConfig().relinkCooldownMillisReductionPerLevel));
  }

  @ConfigDescription("Gear linked at an anvil survives death, grows with collected XP and sheds its curses.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Experience levels it costs to keep the linked item through a death, before level scaling.", impact = "Higher values make each save dearer.")
    double saveCostBase = 6;
    @ConfigDoc(value = "Experience levels removed from the save cost per level.", impact = "Higher values make higher levels cheaper.")
    double saveCostReductionPerLevel = 2;
    @ConfigDoc(value = "Lowest save cost in experience levels.", impact = "Zero lets the top level save for free.")
    int minimumSaveCost = 1;
    @ConfigDoc(value = "Charge gained per vanilla XP point before level scaling.", impact = "Higher values grow linked gear faster.")
    double chargeRateBase = 2;
    @ConfigDoc(value = "Charge rate added per level.", impact = "Higher values widen the gap between levels.")
    double chargeRatePerLevel = 1;
    @ConfigDoc(value = "Charge needed to raise one enchantment a level.", impact = "Higher values make growth slower.")
    int chargeThreshold = 120;
    @ConfigDoc(value = "Time before another item can be linked, before level scaling, in milliseconds.", impact = "Higher values make relinking rarer.")
    double relinkCooldownMillisBase = 30000;
    @ConfigDoc(value = "Relink cooldown removed per level, in milliseconds.", impact = "Higher values allow faster relinks at higher levels.")
    double relinkCooldownMillisReductionPerLevel = 8000;
    @ConfigDoc(value = "Shortest relink cooldown, in milliseconds.", impact = "Lower values allow more frequent relinks.")
    double minimumRelinkCooldownMillis = 5000;
    @ConfigDoc(value = "Whether linked gear can ascend an enchantment past its vanilla maximum.", impact = "False removes Ascension and puts every ascended item to sleep.")
    boolean ascension = true;
    @ConfigDoc(value = "Enchantments that may ascend.", impact = "Remove an id to keep it at its vanilla maximum. Single-level enchantments never ascend.")
    List<String> ascendable = List.of("minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods",
        "minecraft:efficiency", "minecraft:unbreaking", "minecraft:fortune", "minecraft:looting", "minecraft:power",
        "minecraft:protection", "minecraft:fire_protection", "minecraft:blast_protection",
        "minecraft:projectile_protection", "minecraft:feather_falling");
    @ConfigDoc(value = "Ascended enchantments one item may hold, before level scaling.", impact = "Higher values allow more ascensions per item.")
    double ascensionsBase = 0.5;
    @ConfigDoc(value = "Ascended enchantments added per level.", impact = "Higher values add ascensions sooner.")
    double ascensionsPerLevel = 0.5;
    @ConfigDoc(value = "Experience levels one ascension costs, before level scaling.", impact = "Higher values make ascending dearer.")
    double ascensionCostBase = 35;
    @ConfigDoc(value = "Experience levels removed from the ascension cost per level.", impact = "Higher values make higher levels cheaper.")
    double ascensionCostReductionPerLevel = 5;
    @ConfigDoc(value = "How often each online player's ascended gear is woken or put to sleep, in milliseconds.", impact = "Lower values react faster to gear changing hands.")
    long settleIntervalMillis = 1000;
  }
}
