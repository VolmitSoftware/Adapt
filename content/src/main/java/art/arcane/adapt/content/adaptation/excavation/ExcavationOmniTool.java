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

package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

public class ExcavationOmniTool extends SimpleAdaptation<ExcavationOmniTool.Config> {
  public static final Id ID = Id.adapt("excavation/omnitool");
  public static final PlayerPreference<CommonPreferences.Toggle> COMBAT = CommonPreferences.toggle("combat-selection", Text.key("adapt.excavation.preferences.excavationomnitool.combat-selection"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> MINING = CommonPreferences.toggle("mining-selection", Text.key("adapt.excavation.preferences.excavationomnitool.mining-selection"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> SOUNDS = CommonPreferences.toggle("swap-sounds", Text.key("adapt.excavation.preferences.excavationomnitool.swap-sounds"), CommonPreferences.Toggle.ON);

  private static final OmniTool omniTool = new OmniTool();
  private Subscription splitKey = Subscription.NONE;

  public ExcavationOmniTool() {
    super(ID);
    registerConfiguration(ExcavationOmniTool.Config.class);
    setLocalizationKey("adapt.excavation.omni_tool");
    registerGiveItem(Id.adapt("excavation/omni_tool"), () -> omniTool.build(netherite("pickaxe"), netherite("axe"),
        netherite("shovel"), netherite("sword")));
    setIcon(Id.minecraft("disc_fragment_5"));
    setInterval(20202);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_pickaxe"))
        .key("challenge_excavation_omni_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_pickaxe"))
            .key("challenge_excavation_omni_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_excavation_omni_1k", "excavation.omni-tool.auto-swaps", 1000, 400);
    registerMilestone("challenge_excavation_omni_25k", "excavation.omni-tool.auto-swaps", 25000, 1500);
  }

  private static ItemRef netherite(String tool) {
    return AdaptApi.platform().host().items().create(Id.minecraft("netherite_" + tool), 1);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, COMBAT, MINING, SOUNDS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.excavation.omni_tool.lore1").resolve());
    v.addLore(TextFormat.GRAY + Text.key("adapt.excavation.omni_tool.lore2").resolve());
    v.addLore(TextFormat.GRAY + Text.key("adapt.excavation.omni_tool.lore5").resolve());
    statLore(v, TextFormat.GREEN, "", level + getConfig().startingSlots, 6);
    v.addLore(TextFormat.UNDERLINE + Text.key("adapt.excavation.omni_tool.lore7").resolve());


  }


  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && validateTool(p.inventory().mainHand())) {
      ItemRef hand = p.inventory().mainHand();
      if (remainingDurability(hand) <= 2) {
        e.setCancelled(true);
        return;
      }
      if (!hasActiveAdaptation(p) && validateTool(hand)) {
        e.setCancelled(true);
        refuse(p);
        return;
      }

      if (!validateTool(hand)) {
        return;
      }
      if (preferenceEnabled(p, COMBAT) && !ItemKinds.isSword(hand)) {
        AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextSword(hand)));
        swapFx(p);
      }
      if (hand.damage() > 0) {
        if ((maxDurability(hand) - hand.damage() - 2) <= 2) {
          e.setCancelled(true);
          nearBreakFx(p);
        }
      }

    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    ItemRef hand = p.inventory().mainHand();
    if (validateTool(hand)) {
      if (remainingDurability(hand) <= 2) {
        e.setCancelled(true);
        return;
      }


      if (!hasActiveAdaptation(p)) {
        e.setCancelled(true);
        refuse(p);
      }
    }
  }

  private void refuse(PlayerRef p) {
    HudStatus.show(p, TextFormat.RED + Text.key("adapt.excavation.omni_tool.needs")
        .withMarkup("adaptation", Text.key("adapt.excavation.omni_tool.name").resolve()).resolve());
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (validateTool(p.inventory().mainHand())) {
      if (remainingDurability(p.inventory().mainHand()) <= 2) {
        e.setCancelled(true);
        return;
      }

      if (!hasActiveAdaptation(p)) {
        return;
      }
      InteractAction action = e.action();
      if (action == InteractAction.RIGHT_CLICK_BLOCK || action == InteractAction.RIGHT_CLICK_AIR) {
        if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
          return;
        }
        ItemRef hand = p.inventory().mainHand();
        BlockRef block = action == InteractAction.RIGHT_CLICK_BLOCK ? e.clickedBlock() : p.targetBlock(5);
        if (block != null) {
          if (OmniToolBlocks.isFarmable(block.type())) {
            if (!ItemKinds.isHoe(hand)) {
              e.setCancelled(true);
              AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextHoe(hand)));
              swapFx(p);
              if (hand.damage() > 0) {
                if ((maxDurability(hand) - hand.damage() - 2) <= 2) {
                  nearBreakFx(p);
                }
              }
            }
          } else if (OmniToolBlocks.isBurnable(block.type())) {
            AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextFnS(hand)));
            swapFx(p);
            if (hand.damage() > 0) {
              if ((maxDurability(hand) - hand.damage() - 2) <= 2) {
                e.setCancelled(true);
                nearBreakFx(p);
              }
            }
          }
        }
      }
    }

  }

  @Override
  protected void onRuntimeActivated() {
    splitKey = BindingRoute.on(this, ExcavationDeclarations.OMNI_SPLIT, this::pressed);
  }

  @Override
  public void unregister() {
    splitKey.cancel();
    super.unregister();
  }

  /** Splits only a drop nothing else cancelled or took, such as Rift's pocket store on the same gesture. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    PlayerRef p = e.player();
    if (!e.itemDrop().isValid() || !p.isSneaking()
        || !BindingRoute.vanilla(p, ExcavationDeclarations.OMNI_SPLIT)) {
      return;
    }
    ItemRef dropped = e.itemDrop().item();
    if (validateTool(dropped)) {
      e.itemDrop().remove();
      split(p, dropped);
    }
  }

  private void pressed(PlayerRef p) {
    ItemRef held = p.inventory().mainHand();
    if (validateTool(held)) {
      p.inventory().setMainHand(AdaptApi.platform().host().items().empty());
      split(p, held);
    }
  }

  private void split(PlayerRef p, ItemRef tool) {
    List<ItemRef> drops = omniTool.explode(tool);
    splitFx(p);
    Loc hand = p.eyeLocation().add(0D, -0.4D, 0D);
    int spread = 0;
    for (ItemRef i : drops) {
      double angle = (Math.PI * 2D * spread++) / Math.max(1, drops.size());
      ExcavationFidelity.flyTo(i, hand, p.location().add(Math.cos(angle) * 1.2D, 0.1D, Math.sin(angle) * 1.2D),
          null);
      p.world().dropItem(p.location().position(), i);
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    if (!preferenceEnabled(p, MINING)) {
      return;
    }
    BlockRef b = e.block();
    ItemRef hand = p.inventory().mainHand();

    if (validateTool(hand)) {
      if (!hasActiveAdaptation(p)) {
        return;
      }

      Id type = b.type();
      if (omniTool.ruled(hand)) {
        String kind = OmniToolBlocks.prefersAxe(type) ? "axe" : OmniToolBlocks.prefersShovel(type) ? "shovel"
            : OmniToolBlocks.prefersSword(type) ? "sword" : "pickaxe";
        if (!kind.equals("sword")) {
          if (omniTool.show(hand, kind)) {
            AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(hand));
            addStat(p, "excavation.omni-tool.auto-swaps", 1);
            ExcavationFidelity.cue(this, p, "omni_mode", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, p,
                (FxEmitter fx) -> { });
          }
          return;
        }
      }
      if (OmniToolBlocks.prefersAxe(type)) {
        if (!ItemKinds.isAxe(hand)) {
          AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextAxe(hand)));
          itemDelegate(e, hand);
        }
      } else if (OmniToolBlocks.prefersShovel(type)) {
        if (!ItemKinds.isShovel(hand)) {
          AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextShovel(hand)));
          itemDelegate(e, hand);
        }
      } else if (OmniToolBlocks.prefersSword(type)) {
        if (!ItemKinds.isSword(hand)) {
          AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextSword(hand)));
          itemDelegate(e, hand);
        }
      } else {
        if (!ItemKinds.isPickaxe(hand)) {
          AdaptApi.scheduler().runEntity(p, () -> p.inventory().setMainHand(omniTool.nextPickaxe(hand)));
          itemDelegate(e, hand);
        }
      }
    }
  }


  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !storageSlot(e) || e.click() != ClickKind.SHIFT_LEFT
        || e.action() != InventoryAction.MOVE_TO_OTHER_INVENTORY || e.cursor() == null || e.currentItem() == null) {
      return;
    }
    ItemRef cursor = e.cursor().copy();
    ItemRef clicked = e.currentItem().copy();
    if (cursor.type().isAir() || clicked.type().isAir() || !OmniToolBlocks.isTool(cursor.type())
        || !OmniToolBlocks.isTool(clicked.type()) || !omniTool.supportsItem(cursor) || !omniTool.supportsItem(clicked)) {
      return;
    }

    e.setCancelled(true);
    int cursorComponents = omniTool.explode(cursor).size();
    int clickedComponents = omniTool.explode(clicked).size();
    int slots = masterworked(player) ? Math.max(getSlots(level), getConfig().masterworkSlots) : getSlots(level);
    if (!fitsCapacity(cursorComponents, clickedComponents, slots)) {
      fx(player, FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_BEACON_DEACTIVATE, 1f, 0.77f);
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.excavation.omni_tool.at_most")
          .withMarkup("slots", String.valueOf(slots)).resolve());
      return;
    }
    e.setCursor(AdaptApi.platform().host().items().empty());
    ItemRef merged = omniTool.build(cursor, clicked);
    OmniTool.slots(merged, cursorComponents + clickedComponents, slots, 0);
    e.setCurrentItem(merged);
    mergeFx(player);
  }

  /** A real storage slot of the player or a container; never a station's result, input or a menu's own kind. */
  private static boolean storageSlot(InventoryClickEvent e) {
    if (e.slotKind() != SlotKind.CONTAINER && e.slotKind() != SlotKind.QUICKBAR) {
      return false;
    }
    InventoryKind kind = e.clickedKind();
    return kind == InventoryKind.PLAYER || kind == InventoryKind.CHEST || kind == InventoryKind.ENDER_CHEST
        || kind == InventoryKind.BARREL || kind == InventoryKind.SHULKER_BOX;
  }

  private void itemDelegate(BlockDamageEvent e, ItemRef hand) {
    PlayerRef p = e.player();
    addStat(p, "excavation.omni-tool.auto-swaps", 1);
    swapFx(p);
    if (hand.damage() > 0) {
      if ((maxDurability(hand) - hand.damage() - 2) <= 2) {
        e.setCancelled(true);
        nearBreakFx(p);
      }
    }
  }

  private void swapFx(PlayerRef p) {
    boolean sounds = preferenceEnabled(p, SOUNDS);
    ExcavationFidelity.cue(this, p, "omni_mode", FxArgs.builder().flag("quiet", !sounds).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, 6, 0, 1.0D, 0, 0.3D, 0.05D)
              .particle(Particles.CRIT, 3, 0, 1.0D, 0, 0.3D, 0.1D);
          if (sounds) {
            fx.sound(Sounds.ITEM_ARMOR_EQUIP_ELYTRA, 1f, 0.77f);
          }
        });
  }

  private void nearBreakFx(PlayerRef p) {
    ExcavationFidelity.cue(this, p.location(), "tool_strain", FxArgs.builder().vector("direction", p.location().direction())
            .id("sound", Sounds.ENTITY_IRON_GOLEM_STEP).number("pitch", 0.77D).build(), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx
            .particle(Particles.SMOKE, 3, 0, 1.0D, 0, 0.2D, 0.01D)
            .particle(Particles.CRIT, 1, 0, 1.0D, 0, 0.2D, 0.05D)
            .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.25f, 0.77f));
  }

  private void splitFx(PlayerRef p) {
    ExcavationFidelity.cue(this, p.location(), "omni_split", FxArgs.builder().vector("direction", p.location().direction())
            .build(), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 8, 0, 1.0D, 0, 0.4D, 0.1D)
            .chord(Sounds.ENTITY_IRON_GOLEM_DEATH, 0.25f, 0.77f, Sounds.ITEM_TRIDENT_RETURN, 0.3f, 1.2f));
  }

  private void mergeFx(PlayerRef p) {
    ExcavationFidelity.cue(this, p.location(), "omni_merge", FxArgs.builder().vector("direction", p.location().direction())
            .build(), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.WAX_ON, 10, 0, 1.0D, 0, 0.4D, 0.05D)
            .particle(Particles.ELECTRIC_SPARK, 5, 0, 1.0D, 0, 0.4D, 0.1D)
            .chord(Sounds.ITEM_ARMOR_EQUIP_ELYTRA, 1f, 0.77f, Sounds.BLOCK_ANVIL_USE, 0.4f, 1.4f));
  }

  private boolean validateTool(ItemRef item) {
    return omniTool.isMultiItem(item);
  }

  private static int maxDurability(ItemRef item) {
    return AdaptApi.platform().host().items().maxDurability(item.type());
  }

  private static int remainingDurability(ItemRef item) {
    return maxDurability(item) - item.damage();
  }

  static boolean fitsCapacity(int firstComponents, int secondComponents, int capacity) {
    return (long) firstComponents + secondComponents <= capacity;
  }

  public int getSlots(int level) {
    return getConfig().startingSlots + level;
  }

  @ConfigDescription("Dynamically merge and swap tools on the fly based on what you are mining.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Starting Slots for the Excavation Omni Tool adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int startingSlots = 1;
    @ConfigDoc(value = "Tools an omni-tool can hold at any level while the skill is masterworked.", impact = "Five holds every tool kind at once.")
    int masterworkSlots = 5;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
