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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class ExcavationGraveDigger extends SimpleAdaptation<ExcavationGraveDigger.Config> {
  static final int RISE_TICKS = 30;
  public static final Id ID = Id.adapt("excavation/grave_digger");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final DataKey<Byte> GRAVE_MOB_KEY = DataKey.adapt("excavation_grave_mob", DataCodecs.BYTE);
  private final Cooldowns graveCooldowns = cooldowns();
  private final ExcavationLoot loot = new ExcavationLoot();

  public ExcavationGraveDigger() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bone"));
    setInterval(4310);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_excavation_gravedigger_300")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_excavation_gravedigger_300", "excavation.grave-digger.bones-unearthed", 300, 450);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getLootChance(level), 1), 1);
    statLore(v, TextFormat.RED, "+ ", Format.pc(getGraveChance(level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDeathEvent e) {
    if (!CombatXp.isGraveMob(e.entity())) {
      return;
    }

    ExcavationFidelity.cue(this, e.entity().location().add(0, 0.5, 0), "grave_soul", FxArgs.EMPTY,
        FxPriority.TRANSITION, FxKind.AESTHETIC, e.killer(), (FxEmitter fx) -> fx
            .particle(Particles.SOUL, 8, 0, 0.3D, 0, 0.3D, 0.01D)
            .particle(Particles.ASH, 3, 0, 0.2D, 0, 0.2D, 0.01D)
            .sound(Sounds.BLOCK_SOUL_SAND_BREAK, 0.6f, 0.8f));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (!ExcavationFinds.isGraveSoil(e.block().type())) {
      return;
    }

    PlayerRef p = e.player();
    if (!ItemKinds.isShovel(p.inventory().mainHand())) {
      return;
    }

    BlockActionContext context = resolveBlockBreakContext(p, e.block().location());
    if (context == null || Mutations.farmed(e.block())) {
      return;
    }

    int level = context.level();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Loc center = e.block().center();

    if (random.nextDouble() < getLootChance(level)) {
      dropLoot(p, center, random);
    }

    if (random.nextDouble() < getGraveChance(level)
        && graveCooldowns.isReady(p.uuid(), (long) getConfig().graveCooldownMillis)) {
      graveCooldowns.mark(p.uuid(), (long) getConfig().graveCooldownMillis);
      disturbGrave(p, e.block().location());
    }
  }

  /** Raises a zombie or skeleton grave mob over the dug block, hunting {@code digger}; null when nothing spawned. */
  public static @Nullable EntityRef raiseGrave(PlayerRef digger, Loc blockLocation) {
    Loc spawnAt = blockLocation.add(0.5, 0, 0.5);
    Id graveType = ThreadLocalRandom.current().nextBoolean() ? Id.minecraft("zombie") : Id.minecraft("skeleton");
    return spawnAt.world().spawn(graveType, spawnAt, (EntityRef spawned) -> {
      spawned.data().set(GRAVE_MOB_KEY, (byte) 1);
      if (spawned instanceof MobRef mob) {
        mob.setTarget(digger);
      }
    });
  }

  private void dropLoot(PlayerRef p, Loc center, ThreadLocalRandom random) {
    ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, random);
    if (roll == null) {
      return;
    }

    ExcavationFinds.unearthBones(this, p, center, roll);
    addStat(p, "excavation.grave-digger.bones-unearthed", 1);
    xp(p, getConfig().xpPerLoot);
  }

  private void disturbGrave(PlayerRef p, Loc blockLocation) {
    EntityRef grave = raiseGrave(p, blockLocation);
    if (grave == null) {
      return;
    }
    GravediggersLot.shield(this, p);

    BlockStateRef soilData = AdaptApi.platform().host().items().blockState(Id.minecraft("dirt"));
    if (masterworked(p)) {
      int daze = Math.max(0, getConfig().masterworkExtraDazeTicks);
      rise(grave, p, daze);
      if (grave instanceof MobRef mob) {
        mob.addEffect(EffectInstance.of(SLOWNESS, RISE_TICKS + daze, Math.max(0, getConfig().masterworkSlownessAmplifier)));
      }
    } else {
      rise(grave, p);
    }
    ExcavationFidelity.cue(this, grave.location().add(0, 0.1, 0), "grave_rise", FxArgs.builder()
            .entity("mob", grave.uuid()).integer("ticks", RISE_TICKS).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        p, (FxEmitter ignored) -> {
          if (!Declarations.registered()) {
            graveFx(grave, soilData, p);
          }
        });
    addStat(p, "excavation.grave-digger.graves-disturbed", 1);
    xp(p, getConfig().xpPerGrave);
  }

  /**
   * Claws a grave mob up out of the ground where the client draws the rise: its AI stays off until it is out.
   * Elsewhere the mob is simply there.
   */
  public static void rise(EntityRef grave, @Nullable PlayerRef target) {
    rise(grave, target, 0);
  }

  /** {@link #rise}, with the mob left dazed {@code extraDazeTicks} longer, drawn rise or not. */
  private static void rise(EntityRef grave, @Nullable PlayerRef target, int extraDazeTicks) {
    if (!(grave instanceof MobRef mob)) {
      return;
    }
    int dazed = (ExcavationFidelity.layer(grave, "grave_rise", 0, null, RISE_TICKS) ? RISE_TICKS : 0) + extraDazeTicks;
    if (dazed <= 0) {
      return;
    }
    mob.setAware(false);
    AdaptApi.scheduler().runEntity(grave, () -> {
      mob.setAware(true);
      if (target != null && target.isOnline()) {
        mob.setTarget(target);
      }
    }, dazed);
  }

  private void graveFx(EntityRef grave, BlockStateRef soilData, PlayerRef p) {
    timeline(grave.location().add(0, 0.1, 0), FxKind.AESTHETIC, p)
        .duration(10)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {
            fx.particle(Particles.blockCrack(soilData), 10, 0, 0.2D, 0, 0.3D, 0.15D)
                .column(Particles.SMOKE, 6, 1.5D)
                .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1.0f, 0.4f);
          }
          if (tick == 5) {
            fx.particle(Particles.SOUL, 14, 0, 1.0D, 0, 0.3D, 0.02D)
                .chord(Sounds.ENTITY_SKELETON_HURT, 0.8f, 0.6f, Sounds.AMBIENT_CAVE, 0.5f, 0.5f);
          }
        })
        .start();
  }

  private double getLootChance(int level) {
    return Math.min(getConfig().maxLootChance, getConfig().lootChanceBase + (getLevelPercent(level) * getConfig().lootChanceFactor));
  }

  private double getGraveChance(int level) {
    return Math.min(getConfig().maxGraveChance, getConfig().graveChanceBase + (getLevelPercent(level) * getConfig().graveChanceFactor));
  }


  static void unearthFx(Adaptation<?> owner, Loc center, boolean bony, PlayerRef cause) {
    ExcavationFidelity.cue(owner, center, "bone_unearth", FxArgs.builder().flag("bony", bony).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, cause, (FxEmitter fx) -> fx
            .particle(Particles.ASH, 8, 0, 0, 0, 0.25D, 0.01D)
            .particle(bony ? Particles.SOUL : Particles.ENCHANT, bony ? 5 : 3, 0, 0.3D, 0, 0.2D, 0.02D)
            .chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.7f, 0.8f, Sounds.BLOCK_BONE_BLOCK_BREAK, 0.6f, 1.0f));
  }

  @ConfigDescription("Digging earthen ground can unearth bone loot, and rarely disturbs a hostile grave.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Loot Chance Base for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lootChanceBase = 0.008;
    @ConfigDoc(value = "Controls Loot Chance Factor for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double lootChanceFactor = 0.035;
    @ConfigDoc(value = "Controls Max Loot Chance for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxLootChance = 0.045;
    @ConfigDoc(value = "Controls Grave Chance Base for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double graveChanceBase = 0.001;
    @ConfigDoc(value = "Controls Grave Chance Factor for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double graveChanceFactor = 0.004;
    @ConfigDoc(value = "Controls Max Grave Chance for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxGraveChance = 0.005;
    @ConfigDoc(value = "Controls Grave Cooldown Millis for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double graveCooldownMillis = 45000;
    @ConfigDoc(value = "Weighted loot table entries formatted as MATERIAL:weight:min:max.", impact = "Adding entries or raising weights changes which bone loot drops and how often.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.BONE_TABLE);
    @ConfigDoc(value = "Controls Xp Per Loot for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerLoot = 8;
    @ConfigDoc(value = "Controls Xp Per Grave for the Excavation Grave Digger adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerGrave = 35;
    @ConfigDoc(value = "Extra ticks a grave mob stays dazed after rising while the skill is masterworked.", impact = "Higher values give a longer free opening on dug-up mobs.")
    int masterworkExtraDazeTicks = 60;
    @ConfigDoc(value = "Slowness amplifier a grave mob rises with while the skill is masterworked.", impact = "Higher values slow dug-up mobs more.")
    int masterworkSlownessAmplifier = 1;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
