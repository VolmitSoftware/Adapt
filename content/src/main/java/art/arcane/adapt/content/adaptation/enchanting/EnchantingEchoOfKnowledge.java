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
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class EnchantingEchoOfKnowledge extends SimpleAdaptation<EnchantingEchoOfKnowledge.Config> {
  public static final Id ID = Id.adapt("enchanting/echo_of_knowledge");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.enchanting.preferences.enchantingechoofknowledge.sneak"), CommonPreferences.Toggle.OFF);

  private final Cooldowns chargeThrottle = cooldowns();

  public EnchantingEchoOfKnowledge() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("knowledge_book"));
    setInterval(1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("knowledge_book"))
        .key("challenge_enchanting_echo_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanted_book"))
            .key("challenge_enchanting_echo_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchanting_echo_25", "enchanting.echo-of-knowledge.levels-charged", 25, 400);
    registerMilestone("challenge_enchanting_echo_250", "enchanting.echo-of-knowledge.levels-charged", 250, 1200);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getChargeRate(level), 1), 1);
    statLore(v, Math.max(1, getConfig().chargeThreshold), 2);
  }

  static double echoChargeRate(double base, double factor, double levelPercent) {
    return base + (levelPercent * factor);
  }

  public double getChargeRate(int level) {
    return echoChargeRate(getConfig().chargeRateBase, getConfig().chargeRateFactor, getLevelPercent(level));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    PlayerRef p = e.player();
    if (e.amount() <= 0) {
      return;
    }

    PlayerInventoryRef inventory = p.inventory();
    if (isChargeableBook(inventory.mainHand())) {
      charge(p, inventory.mainHand(), e.amount(), inventory::setMainHand);
    } else if (masterworked(p) && isChargeableBook(inventory.offHand())) {
      charge(p, inventory.offHand(), e.amount(), inventory::setOffHand);
    }
  }

  /**
   * Charges a copy of {@code held} with {@code points} of collected XP at the player's charge rate and hands the copy
   * to {@code put} when the charge changed it.
   */
  void charge(PlayerRef p, ItemRef held, double points, Consumer<ItemRef> put) {
    int level = getActiveLevel(p);
    if (level <= 0 || preferenceEnabled(p, SNEAK) && !p.isSneaking()) {
      return;
    }

    ItemRef book = held.copy();
    int gain = Math.max(1, (int) Math.round(points * getChargeRate(level)));
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(book, gain, Math.max(1, getConfig().chargeThreshold));
    if (!charge.changed()) {
      return;
    }

    put.accept(book);
    if (charge.upgraded() != null) {
      addStat(p, "enchanting.echo-of-knowledge.levels-charged", 1);
      xp(p, getConfig().skillXpOnUpgrade);
      EnchantingEchoes.announce(p, charge.upgraded());
      upgradeFx(p);
      return;
    }

    UUID id = p.uuid();
    if (chargeThrottle.isReady(id, 400L)) {
      chargeThrottle.mark(id);
      EnchantingCues.play(this, p.eyeLocation(), EnchantingDeclarations.CUE_ECHO_CHARGE, EnchantingCues.facing(p), FxPriority.AMBIENT, p,
          (FxEmitter fx) -> fx
              .particle(Particles.ENCHANT, 3, 0, 0, 0, 0.3D, 0.03D)
              .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.25F, 1.8F));
    }
  }

  static boolean isChargeableBook(ItemRef item) {
    return ItemKinds.isItem(item)
        && item.type().equals(EnchantingBooks.ENCHANTED_BOOK)
        && !item.storedEnchantments().isEmpty();
  }


  private void upgradeFx(PlayerRef p) {
    EnchantingCues.play(this, p, EnchantingDeclarations.CUE_ECHO_FLARE, FxArgs.builder().flag("held", true).build(),
        FxPriority.TRANSITION, p, (FxEmitter ignored) -> {
          if (!EnchantingCues.registered()) {
            upgradeParticles(p);
          }
        });
  }

  private void upgradeParticles(PlayerRef p) {
    timeline(p, FxKind.AESTHETIC, p)
        .duration(10)
        .priority(FxPriority.TRANSITION)
        .cullRadius(18.0D)
        .frame((f, tick, progress) -> {
          if (tick == 0) {
            Looks.gatherRig(this, p.location(), 0.95D, 1.6D, 10, f.color(), FxKind.AESTHETIC, p);
            f.chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.5F, Sounds.ENTITY_PLAYER_LEVELUP, 0.5F, 1.6F);
          }
          if (tick == 5) {
            f.column(Particles.CRIT, 5, 1.5D)
                .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.4F);
          }
        })
        .start();
  }

  @ConfigDescription("Hold an enchanted book while collecting XP to charge it and upgrade an enchantment within vanilla caps.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Charge Rate Base for the Enchanting Echo Of Knowledge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double chargeRateBase = 1;
    @ConfigDoc(value = "Controls Charge Rate Factor for the Enchanting Echo Of Knowledge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double chargeRateFactor = 3;
    @ConfigDoc(value = "Controls Charge Threshold for the Enchanting Echo Of Knowledge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int chargeThreshold = 120;
    @ConfigDoc(value = "Controls Skill Xp On Upgrade for the Enchanting Echo Of Knowledge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skillXpOnUpgrade = 35;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 3;
    }
  }
}
