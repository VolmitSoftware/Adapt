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

package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.multiItems.MultiArmor;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;

public class BlockingMultiArmor extends SimpleAdaptation<BlockingMultiArmor.Config> {
  public static final Id ID = Id.adapt("blocking/multiarmor");
  private static final Id ELYTRA = Id.minecraft("elytra");
  private static final Set<Id> MULTI_ARMORABLE = Set.of(
      ELYTRA,
      Id.minecraft("chainmail_chestplate"),
      Id.minecraft("diamond_chestplate"),
      Id.minecraft("golden_chestplate"),
      Id.minecraft("iron_chestplate"),
      Id.minecraft("leather_chestplate"),
      Id.minecraft("netherite_chestplate")
  );
  private static final MultiArmor multiarmor = new MultiArmor();
  private static final long SWAP_COOLDOWN_MILLIS = 3000L;
  private final Cooldowns swapCooldowns = cooldowns();
  private final MotionGrant wings = MotionGrant.of(BlockingDeclarations.KERNEL_WING_JUMP);
  private Subscription splitKey = Subscription.NONE;


  public BlockingMultiArmor() {
    super(ID);
    registerConfiguration(BlockingMultiArmor.Config.class);
    setLocalizationKey("adapt.blocking.multi_armor");
    registerGiveItem(Id.adapt("blocking/armored_elytra"), () -> multiarmor.build(
        AdaptApi.platform().host().items().create(ELYTRA, 1),
        AdaptApi.platform().host().items().create(Id.minecraft("netherite_chestplate"), 1)));
    setIcon(ELYTRA);
    setInterval(20202);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("elytra"))
        .key("challenge_blocking_multi_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_chestplate"))
            .key("challenge_blocking_multi_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_blocking_multi_200", "blocking.multi-armor.swaps", 200, 400);
    registerMilestone("challenge_blocking_multi_5k", "blocking.multi-armor.swaps", 5000, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.GROUND, BlockingPreferences.FALL, BlockingPreferences.FALL_DISTANCE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.blocking.multi_armor.lore1").resolve());
    v.addLore(TextFormat.GRAY + "" + TextFormat.GRAY + Text.key("adapt.blocking.multi_armor.lore2").resolve());
    v.addLore(TextFormat.GRAY + Text.key("adapt.blocking.multi_armor.lore5").resolve());
    v.addLore(TextFormat.UNDERLINE + Text.key("adapt.blocking.multi_armor.lore6").resolve());
  }


  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    if (!e.changedBlock()) {
      return;
    }

    PlayerRef p = e.player();
    ItemRef chest = p.inventory().armor(EquipmentSlot.CHEST);
    boolean worn = !chest.isEmpty() && hasActiveAdaptation(p) && validateArmor(chest);
    boolean fallSwap = worn && preferenceEnabled(p, BlockingPreferences.FALL);
    wings.sync(p, ID, MotionTuning.ofLevel(fallSwap ? getActiveLevel(p) : 0));
    if (!worn) {
      return;
    }

    if (!swapReady(p)) {
      return;
    }

    if (p.isOnGround() && !p.isFlying() && preferenceEnabled(p, BlockingPreferences.GROUND)) {
      if (ItemKinds.isChestplate(chest)) {
        return;
      }
      AdaptApi.scheduler().runEntity(p, () -> p.inventory().setArmor(EquipmentSlot.CHEST, multiarmor.nextChestplate(chest)));
      swapCooldowns.mark(p.uuid(), swapCooldownMillis(p));
      transformFx(p, false);
      addStat(p, "blocking.multi-armor.swaps", 1);
    } else if (!MotionGrant.live() && preferenceEnabled(p, BlockingPreferences.FALL)
        && preference(p, BlockingPreferences.FALL_DISTANCE).exceeded(p.fallDistance())) {
      if (ItemKinds.isElytra(chest)) {
        return;
      }
      AdaptApi.scheduler().runEntity(p, () -> p.inventory().setArmor(EquipmentSlot.CHEST, multiarmor.nextElytra(chest)));
      swapCooldowns.mark(p.uuid(), swapCooldownMillis(p));
      transformFx(p, true);
      addStat(p, "blocking.multi-armor.swaps", 1);
    }
  }

  private boolean swapReady(PlayerRef p) {
    return swapCooldowns.isReady(p.uuid(), swapCooldownMillis(p));
  }

  /** Masterwork cuts the wait between swaps down to a short debounce. */
  private long swapCooldownMillis(PlayerRef p) {
    return masterworked(p) ? getConfig().masterworkSwapCooldownMillis : SWAP_COOLDOWN_MILLIS;
  }

  /**
   * Where kernels run, a jump pressed in the air unfolds the wings on that frame, in place of the fall-distance swap a
   * move event later.
   */
  private void glide(PlayerRef p) {
    AdaptApi.scheduler().runEntity(p, () -> {
      ItemRef chest = p.inventory().armor(EquipmentSlot.CHEST);
      if (p.isOnGround() || p.isFlying() || p.isInWater() || p.isClimbing() || chest.isEmpty()
          || !hasActiveAdaptation(p) || !validateArmor(chest) || !preferenceEnabled(p, BlockingPreferences.FALL)
          || !ItemKinds.isChestplate(chest) || !swapReady(p)) {
        return;
      }
      p.inventory().setArmor(EquipmentSlot.CHEST, multiarmor.nextElytra(chest));
      p.setGliding(true);
      swapCooldowns.mark(p.uuid(), swapCooldownMillis(p));
      transformFx(p, true);
      addStat(p, "blocking.multi-armor.swaps", 1);
    });
  }

  @Override
  public void unregister() {
    splitKey.cancel();
    wings.clear(ID);
    super.unregister();
  }

  private void transformFx(PlayerRef p, boolean toElytra) {
    FxArgs args = FxArgs.builder().flag("unfold", toElytra).build();
    if (toElytra) {
      GuardFx.cue(this, p, BlockingDeclarations.CUE_MULTI_ARMOR, args, FxPriority.TRANSITION, p, (FxEmitter emitter) -> emitter
          .column(Particles.WAX_ON, 10, 1.8D)
          .burst(Particles.END_ROD, 3, 0.2D)
          .chord(Sounds.ITEM_ARMOR_EQUIP_ELYTRA, 1.0F, 0.77F, Sounds.ENTITY_IRON_GOLEM_STEP, 0.5F, 0.77F, Sounds.BLOCK_CONDUIT_ACTIVATE, 0.4F, 1.4F));
      ScreenPort.current().play(p, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_RUSH, 0.25F, 2, 1, 5, null));
      return;
    }
    GuardFx.cue(this, p, BlockingDeclarations.CUE_MULTI_ARMOR_FOLD, args, FxPriority.TRANSITION, p, (FxEmitter emitter) -> emitter
        .column(Particles.WAX_ON, 10, 1.8D)
        .burst(Particles.END_ROD, 3, 0.2D)
        .chord(Sounds.ITEM_ARMOR_EQUIP_ELYTRA, 1.0F, 0.77F, Sounds.BLOCK_BEEHIVE_SHEAR, 0.5F, 0.77F, Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.4F, 0.9F));
  }


  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    PlayerRef p = e.player();
    if (e.itemDrop().isDead() || !hasActiveAdaptation(p) || !p.isSneaking() || !BindingRoute.vanilla(p, BlockingDeclarations.SPLIT)) {
      return;
    }
    if (validateArmor(e.itemDrop().item())) {
      ItemRef armor = e.itemDrop().item().copy();
      e.itemDrop().remove();
      split(p, armor);
    }
  }

  /** The split binding on its own key: splits the Multi-Armor in the main hand into its pieces. */
  private void splitHeld(PlayerRef p) {
    ItemRef held = p.inventory().mainHand().copy();
    if (hasActiveAdaptation(p) && validateArmor(held)) {
      p.inventory().setMainHand(AdaptApi.platform().host().items().empty());
      split(p, held);
    }
  }

  private void split(PlayerRef p, ItemRef source) {
    List<ItemRef> drops = multiarmor.explode(source);
    AdaptApi.scheduler().runEntity(p, () -> {
      cue(p, new FxCue(BlockingDeclarations.CUE_ARMOR_SPLIT, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
          .particle(Particles.itemCrack(source), 12, 0, 0.2D, 0, 0.3D, 0.05D)
          .burst(Particles.CRIT, 4, 0.3D)
          .chord(Sounds.ENTITY_IRON_GOLEM_DEATH, 0.25F, 0.77F, Sounds.BLOCK_ANVIL_DESTROY, 0.3F, 1.1F));
      for (ItemRef i : drops) {
        p.world().dropItem(p.location().position(), i);
      }
    });
  }

  @Override
  protected void onRuntimeActivated() {
    splitKey = BindingRoute.on(this, BlockingDeclarations.SPLIT, this::splitHeld);
    wings.onAct(ID, (PlayerRef player, MotionResult result) -> glide(player));
  }


  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (e.clickedKind() != null
        && e.click() == ClickKind.LEFT
        && e.currentItem() != null
        && e.action() == InventoryAction.SWAP_WITH_CURSOR) {
      ItemRef cursor = e.cursor().copy();
      ItemRef clicked = e.currentItem().copy();

      if (cursor.type().equals(ELYTRA) || clicked.type().equals(ELYTRA)) {

        if (multiarmor.explode(cursor).size() > 1 || multiarmor.explode(clicked).size() > 1) {

          if (multiarmor.explode(cursor).size() >= getSlots(level) || multiarmor.explode(clicked).size() >= getSlots(level)) {
            e.setCancelled(true);
            cue(player, new FxCue(BlockingDeclarations.CUE_ARMOR_REFUSE, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
                .particle(Particles.SMOKE, 3, 0, 1.0D, 0, 0.1D, 0.01D)
                .sound(Sounds.BLOCK_BEACON_DEACTIVATE, 1.0F, 0.77F));
            return;
          }
        }
        if (MULTI_ARMORABLE.contains(cursor.type()) && MULTI_ARMORABLE.contains(clicked.type())) {

          if (!cursor.type().isAir() && !clicked.type().isAir() && multiarmor.supportsItem(cursor) && multiarmor.supportsItem(clicked)) {
            e.setCancelled(true);
            e.setCursor(AdaptApi.platform().host().items().empty());
            e.setCurrentItem(multiarmor.build(cursor, clicked));
            cue(player, new FxCue(BlockingDeclarations.CUE_ARMOR_FUSE, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
                .burst(Particles.END_ROD, 8, 0.4D)
                .chord(Sounds.ITEM_ARMOR_EQUIP_ELYTRA, 1.0F, 0.77F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.4F));
          }
        }
      }
    }
  }


  private boolean validateArmor(ItemRef item) {
    return multiarmor.isMultiItem(item);
  }


  private double getSlots(double level) {
    return getConfig().startingSlots + level;
  }

  @ConfigDescription("Bind Elytras to armor for dynamic merge and swap.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Starting Slots for the Blocking Multi Armor adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int startingSlots = 1;
    @ConfigDoc(value = "Wait between chestplate and elytra swaps while Blocking is masterworked, in milliseconds.", impact = "Higher values space out masterworked swaps; the unmasterworked wait is 3 seconds.")
    long masterworkSwapCooldownMillis = 250;

    public Config() {
      baseCost = 5;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 6;
    }
  }
}
