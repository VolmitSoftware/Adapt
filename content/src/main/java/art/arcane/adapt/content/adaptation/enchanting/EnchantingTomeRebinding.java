/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class EnchantingTomeRebinding extends SimpleAdaptation<EnchantingTomeRebinding.Config> {
  private static final Rgb VIOLET = new Rgb(150, 90, 220);
  public static final Id ID = Id.adapt("enchanting/tome_rebinding");
  public static final PlayerPreference<CommonPreferences.Toggle> CONFIRM = CommonPreferences.toggle("confirmation", Text.key("adapt.enchanting.preferences.enchantingtomerebinding.confirmation"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.enchanting.preferences.enchantingtomerebinding.sneak"), CommonPreferences.Toggle.OFF);

  private static final Id ANVIL = Id.minecraft("anvil");
  private static final Id CHIPPED_ANVIL = Id.minecraft("chipped_anvil");
  private static final Id DAMAGED_ANVIL = Id.minecraft("damaged_anvil");

  private Subscription splitKey = Subscription.NONE;

  public EnchantingTomeRebinding() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("writable_book"));
    setInterval(2100);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("writable_book"))
        .key("challenge_enchanting_rebind_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanted_book"))
            .key("challenge_enchanting_rebind_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchanting_rebind_50", "enchanting.tome-rebinding.books-split", 50, 400);
    registerMilestone("challenge_enchanting_rebind_500", "enchanting.tome-rebinding.books-split", 500, 1200);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, CONFIRM, SNEAK), SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getLossChance(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", getXpCost(level), 2);
  }

  static double tomeLossChance(double base, double factor, double levelPercent) {
    return Math.max(0.0D, base - (levelPercent * factor));
  }

  static int tomeXpCost(double base, double factor, int min, double levelPercent) {
    return Math.max(min, (int) Math.round(base - (levelPercent * factor)));
  }

  private double getLossChance(int level) {
    return tomeLossChance(getConfig().lossChanceBase, getConfig().lossChanceFactor, getLevelPercent(level));
  }

  private int getXpCost(int level) {
    return tomeXpCost(getConfig().xpCostBase, getConfig().xpCostFactor, getConfig().minXpCost, costLevelPercent(level));
  }

  @Override
  protected void onRuntimeActivated() {
    splitKey.cancel();
    splitKey = BindingRoute.on(this, EnchantingDeclarations.TOME_SPLIT, this::pressed);
  }

  @Override
  public void unregister() {
    splitKey.cancel();
    splitKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerDropItemEvent e) {
    PlayerRef p = e.player();
    ItemEntityRef droppedItem = e.itemDrop();
    if (droppedItem.isDead()) {
      return;
    }
    ItemRef book = droppedItem.item();
    if (!EnchantingBooks.isMultiEnchantBook(book)) {
      return;
    }

    Loc site = splitSite(p);
    if (site == null) {
      return;
    }

    int level = getActiveInteractLevel(p, site);
    if (level <= 0) {
      return;
    }
    if (!BindingRoute.vanilla(p, EnchantingDeclarations.TOME_SPLIT)) {
      if (BindingRoute.down(p, EnchantingDeclarations.TOME_SPLIT)) {
        e.setCancelled(true);
      }
      return;
    }
    if (BindingRoute.inputOn(this, p, SNEAK) && !p.isSneaking()) {
      return;
    }

    List<ItemRef> books = split(p, book, level, () -> e.setCancelled(true));
    if (books != null) {
      EnchantingBooks.dropSplit(p, droppedItem, books);
      splitDone(p, site, book, books);
    }
  }

  private void pressed(PlayerRef p) {
    ItemRef book = p.inventory().mainHand();
    if (!EnchantingBooks.isMultiEnchantBook(book)) {
      return;
    }
    Loc site = splitSite(p);
    if (site == null) {
      return;
    }

    int level = getActiveInteractLevel(p, site);
    if (level <= 0) {
      return;
    }

    List<ItemRef> books = split(p, book, level, () -> {
    });
    if (books != null) {
      EnchantingBooks.handSplit(p, books);
      splitDone(p, site, book, books);
    }
  }

  /** The anvil the player aims at; with the skill masterworked, a sneaking player splits where they stand. */
  private @Nullable Loc splitSite(PlayerRef p) {
    BlockRef target = p.targetBlock(5);
    if (target != null && isAnvilTarget(target.type())) {
      return target.location();
    }
    return p.isSneaking() && masterworked(p) ? p.location() : null;
  }

  private @Nullable List<ItemRef> split(PlayerRef p, ItemRef book, int level, Runnable keepBook) {
    int cost = getXpCost(level);
    if (p.level() < cost) {
      keepBook.run();
      needsLevels(p, cost);
      FxPresets.failFizzle(this, p);
      return null;
    }

    if (preferenceEnabled(p, CONFIRM) && !confirm(p, "split", book)) {
      keepBook.run();
      return null;
    }
    List<ItemRef> books = EnchantingBooks.splitBook(book, getLossChance(level));
    if (!payExperienceCost(p, "experience-levels", cost, () -> EnchantingBooks.spendLevels(p, cost))) {
      return null;
    }
    return books;
  }

  /** Names the levels a split needs. */
  public static void needsLevels(PlayerRef p, int levels) {
    HudStatus.show(p, TextFormat.RED + Text.key("adapt.enchanting.tome_rebinding.needs").withMarkup("levels", String.valueOf(levels)).resolve());
  }

  private void splitDone(PlayerRef p, Loc site, ItemRef book, List<ItemRef> books) {
    addStat(p, "enchanting.tome-rebinding.books-split", 1);
    xp(p, getConfig().skillXpOnSplit * books.size());
    HudStatus.show(p, TextFormat.LIGHT_PURPLE + Text.key("adapt.enchanting.tome_rebinding.message").withMarkup("count", String.valueOf(books.size())).resolve());
    EnchantingCues.play(this, site.add(0.5D, 1.2D, 0.5D), EnchantingDeclarations.CUE_REBIND,
        FxArgs.builder().integer("books", Math.min(books.size(), 8))
            .integer("lost", book.storedEnchantments().size() > books.size() ? 6 : 0).build(),
        FxPriority.TRANSITION, p, (FxEmitter ignored) -> {
          if (!EnchantingCues.registered()) {
            splitFx(p);
          }
        });
  }

  public static boolean isAnvilTarget(Id material) {
    return material.equals(ANVIL)
        || material.equals(CHIPPED_ANVIL)
        || material.equals(DAMAGED_ANVIL);
  }

  private void splitFx(PlayerRef p) {
    timeline(p, FxKind.AESTHETIC, p)
        .duration(8)
        .priority(FxPriority.TRANSITION)
        .cullRadius(16.0D)
        .frame((f, tick, progress) -> {
          if (tick == 0) {
            TradeLooks.glyphsRig(this, p.location().add(0D, 0.85D, 0D), 0.35D, 1.25D, 0.25D, true, 12, VIOLET,
                FxKind.AESTHETIC, p);
            f.particle(Particles.CRIT, 4, 0, 0.6D, 0, 0.3D, 0.05D)
                .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.9F, 1.2F);
          }
          if (tick == 4) {
            f.column(Particles.END_ROD, 4, 1.3D)
                .chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.4F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.6F);
          }
        })
        .start();
  }


  @ConfigDescription("Drop a multi-enchant book while aiming at an anvil to split it into single-enchant books.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Loss Chance Base for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lossChanceBase = 0.9;
    @ConfigDoc(value = "Controls Loss Chance Factor for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lossChanceFactor = 1.0;
    @ConfigDoc(value = "Controls Xp Cost Base for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpCostBase = 5;
    @ConfigDoc(value = "Controls Xp Cost Factor for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpCostFactor = 3;
    @ConfigDoc(value = "Controls Min Xp Cost for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int minXpCost = 2;
    @ConfigDoc(value = "Controls Skill Xp On Split for the Enchanting Tome Rebinding adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skillXpOnSplit = 14;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
