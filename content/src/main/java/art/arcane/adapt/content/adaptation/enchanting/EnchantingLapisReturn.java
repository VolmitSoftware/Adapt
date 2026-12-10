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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantingLapisReturn extends SimpleAdaptation<EnchantingLapisReturn.Config> {
  public static final Id ID = Id.adapt("enchanting/lapis_return");
  private static final Id LAPIS_LAZULI = Id.minecraft("lapis_lazuli");
  private final Cooldowns cooldown = cooldowns();

  public EnchantingLapisReturn() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("lapis_lazuli"));
    setInterval(20999);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("lapis_lazuli"))
        .key("challenge_enchanting_lapis_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("lapis_block"))
            .key("challenge_enchanting_lapis_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchanting_lapis_100", "enchanting.lapis-return.lapis-saved", 100, 300);
    registerMilestone("challenge_enchanting_lapis_2500", "enchanting.lapis-return.lapis-saved", 2500, 1000);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.enchanting.lapis_return.lore1").resolve());
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getConfig().cooldownMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0 || e.isCancelled() || !paysLapis(p)) {
      return;
    }

    InventoryRef inventory = p.openMenuInventory();
    if (inventory == null) {
      return;
    }
    int lapisBefore = lapisAmount(inventory);
    int cost = lapisCost(e.button());
    if (cost <= 0 || lapisBefore < cost || e.expLevelCost() > p.level() || e.enchantsToAdd().isEmpty()) {
      return;
    }
    if (!cooldown.isReady(p.uuid(), getConfig().cooldownMillis) || ThreadLocalRandom.current().nextDouble() >= getRefundChance(level)) {
      return;
    }

    Refund refund = new Refund(e, inventory, level, lapisBefore, p.enchantmentSeed());
    AdaptApi.scheduler().runEntity(p, () -> completeRefund(refund), 1);
  }

  static int refundAmount(Refund refund) {
    EnchantItemEvent event = refund.event();
    PlayerRef player = event.player();
    if (event.isCancelled() || !player.isOnline() || !paysLapis(player) || event.enchantsToAdd().isEmpty()
        || player.enchantmentSeed() == refund.enchantmentSeed()
        || !refund.inventory().equals(player.openMenuInventory())) {
      return 0;
    }
    int cost = lapisCost(event.button());
    int consumed = refund.lapisBefore() - lapisAmount(refund.inventory());
    if (cost <= 0 || consumed != cost) {
      return 0;
    }
    return Math.max(0, Math.min(refund.level(), consumed));
  }

  private void completeRefund(Refund refund) {
    PlayerRef player = refund.event().player();
    UUID playerId = player.uuid();
    if (!cooldown.isReady(playerId, getConfig().cooldownMillis)) {
      return;
    }
    int amount = refundAmount(refund);
    if (amount <= 0) {
      return;
    }

    cooldown.mark(playerId, getConfig().cooldownMillis);
    Loc drop = player.location();
    List<ItemRef> overflow = player.inventory().addItem(AdaptApi.platform().host().items().create(LAPIS_LAZULI, amount));
    for (ItemRef leftover : overflow) {
      player.world().dropItemNaturally(drop.position(), leftover);
    }
    addStat(player, "enchanting.lapis-return.lapis-saved", amount);
    Loc tableTop = refund.event().table().location().add(0.5D, 1.0D, 0.5D);
    ItemRef refunded = AdaptApi.platform().host().items().create(LAPIS_LAZULI, amount);
    if (EnchantingCues.flyIn(refunded, tableTop, player)) {
      EnchantingCues.play(this, tableTop, EnchantingDeclarations.CUE_LAPIS_POP, FxArgs.builder().integer("count", Math.min(amount, 8)).build(),
          FxPriority.TRANSITION, player, (FxEmitter ignored) -> {
          });
      return;
    }
    lapisRefundFx(refund.event(), drop);
  }

  private static boolean paysLapis(PlayerRef player) {
    return player.gameMode() == GameMode.SURVIVAL || player.gameMode() == GameMode.ADVENTURE;
  }

  private static int lapisCost(int button) {
    return button >= 0 && button < 3 ? button + 1 : 0;
  }

  private static int lapisAmount(InventoryRef inventory) {
    ItemRef lapis = inventory.item(1);
    return lapis != null && LAPIS_LAZULI.equals(lapis.type()) ? Math.max(0, lapis.amount()) : 0;
  }

  private double getRefundChance(int level) {
    return Math.min(getConfig().maxRefundChance, getConfig().refundChanceBase + (costLevelPercent(level) * getConfig().refundChanceFactor));
  }

  private void lapisRefundFx(EnchantItemEvent e, Loc drop) {
    Rgb lapis = new Rgb(38, 97, 156);
    ItemRef fragment = AdaptApi.platform().host().items().create(LAPIS_LAZULI);
    TradeLooks.glyphs(this, drop, 0.8D, 0.25D, 0.9D, false, 12, lapis, FxKind.AESTHETIC, e.player());
    fx(drop.add(0D, 0.2D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, e.player())
        .particle(Particles.itemCrack(fragment), 5, 0, 0, 0, 0.25D, 0.05D)
        .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 0.9F, Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.5F, 1.3F);
    fx(e.table().location().add(0.5D, 1.0D, 0.5D), FxPriority.AMBIENT, FxKind.AESTHETIC, e.player())
        .particle(Particles.GLOW, 3, 0, 0, 0, 0.1D, 0.02D);
  }


  record Refund(EnchantItemEvent event, InventoryRef inventory, int level, int lapisBefore, int enchantmentSeed) {
  }

  @ConfigDescription("Chance to refund paid lapis when enchanting, capped at the amount consumed.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base chance to refund lapis on an enchant.", impact = "Higher values refund lapis more often at every level.")
    double refundChanceBase = 0.1;
    @ConfigDoc(value = "Additional refund chance granted as the adaptation levels up.", impact = "Higher values make high levels refund lapis more often.")
    double refundChanceFactor = 0.2;
    @ConfigDoc(value = "Upper bound on the lapis refund chance.", impact = "Higher values allow the scaled chance to climb further.")
    double maxRefundChance = 0.4;
    @ConfigDoc(value = "Milliseconds after a refund before the next one can happen.", impact = "Higher values refund lapis less often.")
    long cooldownMillis = 20000L;

    public Config() {
      initialCost = 1;
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
    }
  }
}
