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

package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;

public class HerbalismReplant extends SimpleAdaptation<HerbalismReplant.Config> {
  public static final Id ID = Id.adapt("herbalism/replant");
  public static final Id AIR = Id.minecraft("air");
  private static final int STORAGE_SLOTS = 36;
  public static final PlayerPreference<HerbalismPreferences.Materials> MATERIALS = HerbalismPreferences.materials("materials", Text.key("adapt.herbalism.preferences.herbalismreplant.materials"));
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.herbalism.preferences.herbalismreplant.sneak"), CommonPreferences.Toggle.OFF);
  private final HerbalismHarvest harvest = new HerbalismHarvest(this, MATERIALS, (BlockRef crop) -> true,
      (PlayerRef p, boolean replanted) -> {
        if (replanted) {
          addStat(p, "harvest.planted", 1);
          addStat(p, "herbalism.replant.crops-replanted", 1);
        }
        addStat(p, "harvest.blocks", 1);
      });
  private final HerbalismSowing sowing = new HerbalismSowing(this);

  public HerbalismReplant() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("pumpkin_seeds"));
    setInterval(6090);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wheat_seeds"))
        .key("challenge_herbalism_replant_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("composter"))
            .key("challenge_herbalism_replant_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_herbalism_replant_500", "herbalism.replant.crops-replanted", 500, 300);
    registerMilestone("challenge_herbalism_replant_25k", "herbalism.replant.crops-replanted", 25000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MATERIALS, SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getRadius(level), 1);
  }


  private int getCooldown(double factor, int level) {
    if (level == 1) {
      return (int) getConfig().cooldownLvl1;
    }

    return (int) ((getConfig().baseCooldown - (getConfig().cooldownFactor * factor)) + getConfig().bonusCooldown);
  }

  private float getRadius(int lvl) {
    return lvl - getConfig().radiusSub;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if ((action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    if ((action == InteractAction.RIGHT_CLICK_BLOCK && e.useBlock() == UseResult.DENY)
        || (action == InteractAction.RIGHT_CLICK_AIR && e.useItem() == UseResult.DENY)) {
      return;
    }

    PlayerRef p = e.player();
    if (action == InteractAction.RIGHT_CLICK_AIR && AdaptApi.scheduler().isRegionized()) {
      return;
    }
    int lvl = getActiveLevel(p);
    if (lvl <= 0 || preferenceEnabled(p, SNEAK) && !p.isSneaking()) {
      return;
    }

    BlockRef target = BlockClicks.aimed(e, 5);
    if (target == null) {
      return;
    }
    BlockStateRef targetAge = target.state();
    if (targetAge.age() < 0) {
      return;
    }

    if (targetAge.age() != targetAge.maxAge()) {
      return;
    }

    if (!canBlockBreak(p, target.location())) {
      return;
    }

    HerbalismHarvest.Hoe hoe = HerbalismHarvest.readyHoe(this, p);
    if (hoe == null) {
      return;
    }
    ItemRef harvestTool = hoe.tool();

    double footprint = Math.max(1.0D, getRadius(lvl));
    if (AdaptApi.scheduler().isRegionized()
        && !AdaptApi.scheduler().ownsArea(target.location(), footprint, footprint)) {
      return;
    }
    if (!harvest.harvest(p, target, harvestTool)) {
      return;
    }
    p.swingHand(hoe.offHand() ? Hand.OFF_HAND : Hand.MAIN_HAND);

    int learned = Math.max(1, getLevel(p));
    if (hoe.offHand()) {
      damageOffHand(p, 1 + ((learned - 1) * 7));
    } else {
      damageHand(p, 1 + ((learned - 1) * 7));
    }
    int cooldownTicks = getCooldown(getLearnedLevelPercent(p), learned);
    p.setCooldown(hoe.material(), cooldownTicks);
    HudStatus.cooldown(p, this, cooldownTicks * 50L);
    FieldHand.swept(this, p);

    if (lvl > 1) {
      int radius = Math.round(getRadius(lvl));
      int perRing = Math.max(1, getConfig().sweepTicksPerRing);
      Loc center = target.location();
      for (int ring = 1; ring <= radius; ring++) {
        scheduleRing(p, harvestTool, center, ring, (long) ring * perRing);
      }

      if (masterworked(p)) {
        BlockRef farmland = target.relative(0, -1, 0);
        long sweepTicks = (long) radius * perRing;
        AdaptApi.scheduler().runEntity(p, () -> sowEmpty(p, farmland, radius),
            sweepTicks + getConfig().masterworkSowDelayTicks);
      }

      fx(target.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
          .chord(Sounds.ITEM_SHOVEL_FLATTEN, 1F, 0.66F, Sounds.BLOCK_BAMBOO_SAPLING_BREAK, 1F, 0.66F);
    }
  }

  /** One task for each ring, split at chunk boundaries on Folia so each task runs on its blocks' owner. */
  private void scheduleRing(PlayerRef player, ItemRef tool, Loc center, int ring, long delay) {
    boolean regional = AdaptApi.scheduler().isRegionized();
    int endX = center.blockX() + ring;
    int endZ = center.blockZ() + ring;
    for (int x = center.blockX() - ring; x <= endX; ) {
      int minX = x;
      int maxX = regional ? Math.min(endX, x | 15) : endX;
      for (int z = center.blockZ() - ring; z <= endZ; ) {
        int minZ = z;
        int maxZ = regional ? Math.min(endZ, z | 15) : endZ;
        Loc anchor = regional ? new Loc(center.world(), x, center.blockY(), z) : center;
        AdaptApi.scheduler().runAt(anchor,
            () -> harvestRing(player, tool, center, ring, minX, maxX, minZ, maxZ), delay);
        z = maxZ + 1;
      }
      x = maxX + 1;
    }
  }

  private void harvestRing(PlayerRef player, ItemRef tool, Loc center, int ring, int minX, int maxX, int minZ, int maxZ) {
    if (!AdaptApi.scheduler().owns(player) || !player.isOnline()) {
      return;
    }
    WorldRef world = center.world();
    int lowZ = center.blockZ() - ring;
    int highZ = center.blockZ() + ring;
    for (int x = minX; x <= maxX; x++) {
      for (int dy = -ring; dy <= ring; dy++) {
        int y = center.blockY() + dy;
        if (Math.abs(x - center.blockX()) == ring || Math.abs(dy) == ring) {
          for (int z = minZ; z <= maxZ; z++) {
            harvest.harvest(player, world.blockAt(x, y, z), tool);
          }
        } else {
          // For an interior row only the two ends belong to this shell.
          if (minZ == lowZ) {
            harvest.harvest(player, world.blockAt(x, y, lowZ), tool);
          }
          if (maxZ == highZ) {
            harvest.harvest(player, world.blockAt(x, y, highZ), tool);
          }
        }
      }
    }
  }

  /** Sows the empty farmland of the sweep from the first seed stack in the inventory that plants anything there. */
  private void sowEmpty(PlayerRef p, BlockRef origin, int radius) {
    if (!p.isOnline()) {
      return;
    }
    int area = (radius * 2 + 1) * (radius * 2 + 1);
    int slots = Math.min(STORAGE_SLOTS, p.inventory().size());
    for (int slot = 0; slot < slots; slot++) {
      ItemRef stack = p.inventory().item(slot);
      Id cropType = ItemKinds.isItem(stack) ? HerbalismSeedSower.cropType(stack.type()) : null;
      if (cropType == null || !preference(p, MATERIALS).allows(cropType)) {
        continue;
      }
      int planted = sowing.plant(new HerbalismSowing.Request(p, origin, HerbalismSowing.slot(p, slot), stack.type(),
          cropType, radius, area, 0, false)).planted();
      if (planted > 0) {
        addStat(p, "harvest.planted", planted);
        return;
      }
    }
  }

  /**
   * Harvests the ripe {@code crop} as the player on behalf of {@code source}: replants it from its own seeds, hands the
   * produce over as a harvest would, and pays harvest XP unless the crop was farmed. Protection is checked per crop.
   */
  public static boolean harvest(Adaptation<?> source, PlayerRef player, BlockRef crop) {
    HerbalismHarvest harvest = new HerbalismHarvest(source, MATERIALS, (BlockRef grown) -> !Mutations.farmedHarvest(grown),
        (PlayerRef p, boolean replanted) -> {
        });
    ItemRef hand = player.inventory().mainHand();
    return hand != null && harvest.harvest(player, crop, hand.copy());
  }

  /** The puff on a harvested crop; {@code planted} adds the planting sound. */
  public static void harvestFx(Adaptation<?> owner, PlayerRef cause, BlockRef b, boolean planted) {
    harvestFx(owner, cause, b, b.type(), planted);
  }

  /** As {@link #harvestFx(Adaptation, PlayerRef, BlockRef, boolean)}, tinted for {@code crop} read before the harvest. */
  public static void harvestFx(Adaptation<?> owner, PlayerRef cause, BlockRef b, Id crop, boolean planted) {
    HerbalismFidelity.cue(owner, b.location().add(0.5, 0.2, 0.5), "replant", FxArgs.builder()
            .flag("planted", planted).id("crop", crop).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> fx.particle(Particles.HAPPY_VILLAGER, 2, 0, 0, 0, 0.2D, 0.0D)
            .particle(Particles.COMPOSTER, 1, 0, 0, 0, 0.1D, 0.0D));

    if (planted) {
      Fx.now(owner, b.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, cause)
          .sound(Sounds.ITEM_CROP_PLANT, 1F, 0.7F);
    }
  }

  public static void pocketFx(Adaptation<?> owner, PlayerRef p) {
    Fx.now(owner, p.eyeLocation().add(0, -0.4, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
        .chord(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.5F, 1.6F, Sounds.BLOCK_CALCITE_HIT, 0.3F, 1.2F);
  }

  @ConfigDescription("Right-click a crop with a hoe to harvest and replant it.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Cooldown Lvl1 for the Herbalism Replant adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownLvl1 = 2;
    @ConfigDoc(value = "Controls Base Cooldown for the Herbalism Replant adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double baseCooldown = 30;
    @ConfigDoc(value = "Controls Cooldown Factor for the Herbalism Replant adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownFactor = 30;
    @ConfigDoc(value = "Controls Bonus Cooldown for the Herbalism Replant adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusCooldown = 20;
    @ConfigDoc(value = "Controls Radius Sub for the Herbalism Replant adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int radiusSub = 1;
    @ConfigDoc(value = "Ticks between each ring of an area harvest as it spreads outward from the clicked crop.", impact = "Higher values spread the sweep more slowly; 1 is the fastest.")
    int sweepTicksPerRing = 3;
    @ConfigDoc(value = "Ticks after the last ring of a masterworked harvest sweep before its empty farmland is sown.", impact = "Higher values sow later.")
    long masterworkSowDelayTicks = 2;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 2;
    }
  }
}
