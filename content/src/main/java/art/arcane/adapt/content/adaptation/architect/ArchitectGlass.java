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

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

public class ArchitectGlass extends SimpleAdaptation<ArchitectGlass.Config> {
  public static final Id ID = Id.adapt("architect/glass");
  private static final Id AIR = Id.minecraft("air");
  public static final PlayerPreference<Materials> MATERIALS = PlayerPreference.of("materials", Materials.class, Materials.ALL, List.of(
          new PlayerPreference.Choice<>(Materials.ALL, Text.key("adapt.architectglass.preferences.preference_materials_all"), Id.minecraft("glass"), 1),
          new PlayerPreference.Choice<>(Materials.CLEAR, Text.key("adapt.architectglass.preferences.preference_materials_clear"), Id.minecraft("glass_pane"), 1),
          new PlayerPreference.Choice<>(Materials.STAINED, Text.key("adapt.architectglass.preferences.preference_materials_stained"), Id.minecraft("blue_stained_glass"), 1))).labelled(Text.key("adapt.architectglass.preferences.preference_materials"));

  public ArchitectGlass() {
    super(ID);
    registerConfiguration(ArchitectGlass.Config.class);
    setIcon(Id.minecraft("glass"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glass"))
        .key("challenge_architect_glass_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("glass"))
            .key("challenge_architect_glass_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_glass_200", "architect.glass.blocks-recovered", 200, 300);
    registerMilestone("challenge_architect_glass_5k", "architect.glass.blocks-recovered", 5000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MATERIALS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.architect.glass.lore1").resolve());
  }



  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.dropItems() || e.dispatchCancelled() || !e.player().gameMode().isSurvivalLike()) {
      return;
    }
    PlayerRef p = e.player();
    withAdaptedPlayer(p, e, () -> {
      BlockRef block = e.block();
      String materialName = block.type().path();
      Materials selection = preference(p, MATERIALS);
      if ((selection == Materials.CLEAR && materialName.contains("stained"))
          || (selection == Materials.STAINED && !materialName.contains("stained"))) {
        return;
      }
      ItemRef hand = p.inventory().mainHand();
      if (hand.isEmpty() || !ItemKinds.isTool(hand)) {
        if (!canBlockBreak(p, block.location())) {
          return;
        }
        if (materialName.contains("glass") && !materialName.contains("tinted_glass")) {
          Id glass = block.type();
          e.setDropItems(false);
          handBack(p, block, glass);
          addStat(p, "architect.glass.blocks-recovered", 1);
          Mutations.landed(this, p);
          if (masterworked(p)) {
            liftConnected(p, block, glass);
          }
        }
      }
    });
  }

  /** Gives the player one {@code glass} item for the block, flying in where sprites fly, else dropped at the block. */
  private void handBack(PlayerRef p, BlockRef block, Id glass) {
    ItemRef pane = AdaptApi.platform().host().items().create(glass, 1);
    if (ArchitectFlyIns.toPlayer(pane, block.center(), p)) {
      for (ItemRef overflow : p.inventory().addItem(pane)) {
        block.world().dropItemNaturally(block.location().position(), overflow);
      }
    } else {
      block.world().dropItemNaturally(block.location().position(), pane);
    }
    cue(block.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.GLASS_LIFT), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
      TradeLooks.frameRig(this, block.location().add(0.5D, 0.1D, 0.5D), Vec3.UP, TradeLooks.Frame.BLUEPRINT, 0.7D,
          0.35D, 0.6D, 10, new Rgb(180, 230, 255), FxKind.AESTHETIC, p);
      fallback.burst(Particles.REVERSE_PORTAL, 3, 0.2D)
          .chord(Sounds.BLOCK_LARGE_AMETHYST_BUD_BREAK, 0.7f, 1.0f, Sounds.BLOCK_GLASS_BREAK, 0.4f, 1.8f,
              Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3f, 2.0f);
    });
  }

  /**
   * Masterwork: lifts the glass of the same type joined to the lifted block, each one removed once, where the player
   * may break it and no protection plugin vetoes it, and handed back as the lifted block was.
   */
  private void liftConnected(PlayerRef p, BlockRef origin, Id glass) {
    for (BlockRef next : ArchitectBuilds.connected(origin, getConfig().masterworkChainBlocks,
        (BlockRef candidate) -> glass.equals(candidate.type()))) {
      if (!glass.equals(next.type()) || !canBlockBreak(p, next.location()) || !ProtectionProbes.attemptBlockBreakProbe(p, next)) {
        continue;
      }
      next.setType(AIR, true);
      if (!glass.equals(next.type())) {
        handBack(p, next, glass);
      }
    }
  }



  @ConfigDescription("Silk-touch glass blocks when breaking them with an empty hand.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Most joined glass blocks of the same type a masterworked lift takes with the one lifted.", impact = "Higher values lift larger panes of glass at once.")
    int masterworkChainBlocks = 8;

    public Config() {
      permanent = true;
      baseCost = 2;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 2;
    }
  }

  public enum Materials { ALL, CLEAR, STAINED }
}
