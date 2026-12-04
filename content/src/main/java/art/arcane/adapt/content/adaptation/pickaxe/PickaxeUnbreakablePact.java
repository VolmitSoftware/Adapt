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

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.pickaxe.SparePickPull;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
public class PickaxeUnbreakablePact extends SimpleAdaptation<PickaxeUnbreakablePact.Config> {
  public static final Id ID = Id.adapt("pickaxe/unbreakable_pact");
  private final Map<UUID, Long> noticeTimes = playerState();

  public PickaxeUnbreakablePact() {
    super(ID);
    registerConfiguration(PickaxeUnbreakablePact.Config.class);
    setIcon(Id.minecraft("anvil"));
    setInterval(9122);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherite_pickaxe"))
        .key("challenge_pickaxe_pact_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_pact_100", "pickaxe.unbreakable-pact.saves", 100, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PickaxePreferences.NOTICE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.pickaxe.unbreakable_pact.lore1").resolve());
    statLore(v, Format.pc(getIgnoreChance(level), 0), 2);
  }

  private double getIgnoreChance(int level) {
    return Math.min(getConfig().maxIgnoreChance, level * getConfig().ignoreChancePerLevel);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerItemDamageEvent e) {
    ItemRef item = e.item();
    if (!ItemKinds.isPickaxe(item)) {
      return;
    }

    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (preferenceEnabled(p, PickaxePreferences.NOTICE)) {
      int maximum = item.maxDamage();
      long now = System.currentTimeMillis();
      if (maximum - item.damage() - e.damage() <= maximum / 10
          && now - noticeTimes.getOrDefault(p.uuid(), 0L) >= 5_000L) {
        noticeTimes.put(p.uuid(), now);
        HudStatus.show(p, Text.key("adapt.pickaxe.preferences.low_durability").resolve());
      }
    }

    if (ThreadLocalRandom.current().nextDouble() < getIgnoreChance(level)) {
      e.setCancelled(true);
      addStat(p, "pickaxe.unbreakable-pact.damage-ignored", e.damage());
      if (ThreadLocalRandom.current().nextDouble() < 0.2) {
        AxeFidelity.cue(this, p, PickaxesDeclarations.CUE_PACT_BAND, FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
            p, () -> AxeFidelity.cue(this, p, PickaxesDeclarations.CUE_PACT_BAND,
            FxArgs.builder().flag("saved", true).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
            () -> fx(p.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, p)
            .particle(Particles.WAX_ON, 2, 0, 0.2, 0, 0.15, 0.01)));
      }
      return;
    }

    if (PickaxePact.spare(e)) {
      addStat(p, "pickaxe.unbreakable-pact.saves", 1);
      if (masterworked(p)) {
        swapSpare(p);
      }
      cue(p.location().add(0, 1, 0), new FxCue(PickaxesDeclarations.CUE_PACT_SNAP, FxArgs.builder()
              .vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> {
            TradeLooks.frameRig(this, p.location().add(0D, 0.9D, 0D), Vec3.UP, TradeLooks.Frame.BAND, 0.35D, 0.8D, 0D,
                10, null, FxKind.AESTHETIC, p);
            fallback.particle(Particles.CRIT, 6, 0, 0.2, 0, 0.3, 0.1)
                .chord(Sounds.BLOCK_ANVIL_PLACE, 0.4f, 1.8f, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.5f, 0.8f,
                    Sounds.ITEM_TRIDENT_RETURN, 0.3f, 1.0f);
          });
    }
  }

  /** A tick after the pact held the pickaxe in hand, trades it places with the best spare pickaxe in the inventory. */
  private void swapSpare(PlayerRef p) {
    AdaptApi.scheduler().runEntity(p, () -> {
      PlayerInventoryRef inventory = p.inventory();
      int held = inventory.heldSlot();
      int best = SparePickPull.bestSpare(inventory, getConfig().masterworkSpareMinimumDurability);
      if (!p.isOnline() || best < 0 || best == held) {
        return;
      }
      ItemRef worn = inventory.mainHand();
      ItemRef spare = inventory.item(best);
      if (!ItemKinds.isPickaxe(worn) || spare == null || !ItemKinds.isPickaxe(spare)) {
        return;
      }
      inventory.setItem(best, worn.copy());
      inventory.setMainHand(spare.copy());
    }, 1);
  }

  @ConfigDescription("Your pickaxe refuses to break, surviving at 1 durability.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Chance per level to ignore pickaxe durability loss entirely.", impact = "Higher values make the pickaxe lose durability less often at higher levels.")
    double ignoreChancePerLevel = 0.04;
    @ConfigDoc(value = "Maximum total chance to ignore durability loss.", impact = "Higher values allow more durability loss to be ignored at max level.")
    double maxIgnoreChance = 0.25;
    @ConfigDoc(value = "Durability a spare pickaxe needs left to swap into a masterworked hand the pact just held.", impact = "Higher values skip spares that are nearly worn out too.")
    int masterworkSpareMinimumDurability = 10;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
