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

package art.arcane.adapt.content.adaptation.hunter;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class HunterBigGameHunter extends SimpleAdaptation<HunterBigGameHunter.Config> {
  public static final Id ID = Id.adapt("hunter/big_game");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Set<Id> BIG_GAME = Set.of(
      Id.minecraft("ravager"),
      Id.minecraft("iron_golem"),
      Id.minecraft("warden"),
      Id.minecraft("wither"),
      Id.minecraft("ender_dragon"),
      Id.minecraft("elder_guardian"));
  private static final Set<Id> ELITE_GAME = Set.of(
      Id.minecraft("hoglin"),
      Id.minecraft("zoglin"),
      Id.minecraft("piglin_brute"),
      Id.minecraft("ghast"),
      Id.minecraft("evoker"),
      Id.minecraft("polar_bear"),
      Id.minecraft("breeze"));

  public HunterBigGameHunter() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_sword"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ravager_spawn_egg"))
        .key("challenge_hunter_big_game_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("nether_star"))
            .key("challenge_hunter_big_game_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_hunter_big_game_100", "hunter.big-game.big-game-slain", 100, 600);
    registerMilestone("challenge_hunter_big_game_1k", "hunter.big-game.big-game-slain", 1000, 2000);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getBonusDamage(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.pc(getExtraDropChance(level), 0), 2);
  }

  public static boolean isBigGame(Id type) {
    return BIG_GAME.contains(type);
  }

  /** A large mob from {@link #isBigGame} or any boss. */
  public static boolean isLargeQuarry(EntityRef entity) {
    return isBigGame(entity.type()) || entity.has(EntityTrait.BOSS);
  }

  /** Elite mobs the masterworked damage bonus adds on top of {@link #isLargeQuarry}. */
  public static boolean isEliteGame(Id type) {
    return ELITE_GAME.contains(type);
  }

  /** Large quarry or elite game: everything a masterworked Big Game Hunter hits harder. */
  public static boolean isHuntedGame(EntityRef entity) {
    return isLargeQuarry(entity) || isEliteGame(entity.type());
  }

  /** The owner's Big Game Hunter damage bonus against {@code target}, as a fraction; 0 when it does not apply. */
  public double bonus(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    return level <= 0 || !hunts(owner, target) ? 0D : Math.max(0D, getBonusDamage(level));
  }

  private boolean hunts(PlayerRef owner, EntityRef target) {
    return isBigGame(target.type()) || (masterworked(owner) && isHuntedGame(target))
        || TrophyHunter.quarry(this, owner, target);
  }

  /** One more roll of {@code victim}'s own loot table as if {@code killer} had killed it; empty when mobs drop no loot. */
  public static List<ItemRef> extraRoll(LivingRef victim, PlayerRef killer) {
    AnimalOps animals = AdaptApi.platform().host().animals();
    if (victim.world() == null || !animals.mobLoot(victim.world())) {
      return List.of();
    }
    return animals.rollLoot(victim, killer, 0F, ThreadLocalRandom.current());
  }

  static double bonusDamage(double levelPercent, double base, double factor) {
    return base + (levelPercent * factor);
  }

  static double extraDropChance(double levelPercent, double base, double factor, double max) {
    return Math.min(max, base + (levelPercent * factor));
  }

  public double getBonusDamage(int level) {
    return bonusDamage(getLevelPercent(level), getConfig().bonusDamageBase, getConfig().bonusDamageFactor);
  }

  double getExtraDropChance(int level) {
    return extraDropChance(getLevelPercent(level), getConfig().extraDropChanceBase, getConfig().extraDropChanceFactor, getConfig().maxExtraDropChance);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null || !hunts(attack.attacker(), attack.target())) {
      return;
    }

    PlayerRef p = attack.attacker();
    double bonus = getBonusDamage(attack.level());
    if (bonus <= 0) {
      return;
    }

    e.setDamage(e.damage() * (1.0D + bonus));
    EntityRef target = attack.target();
    Vec3 toward = target.location().position().subtract(p.location().position());
    cue(target, new FxCue(HunterFidelity.CUE_BIG_GAME, FxArgs.builder().number("mid", target.height() * 0.5D)
            .number("half_width", target.width() * 0.5D).vector("direction", new Vec3(toward.x(), 0D, toward.z())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 4, 0D, target.height() * 0.5D, 0D, 0.25D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.5F, 0.7F));
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || !isBigGame(victim.type())
        || GolemKillCredit.isGolemKill(victim) || !MobOrigin.paysKillReward(getSkill(), killer, victim)
        || !hasActiveAdaptation(killer) || !canDamageTarget(killer, victim)) {
      return;
    }

    int level = getActiveLevel(killer);
    double chance = getExtraDropChance(level);
    int cap = Math.max(1, getConfig().maxExtraDropsPerKill);
    int added = 0;
    for (ItemRef drop : extraRoll(victim, killer)) {
      if (added >= cap) {
        break;
      }
      if (drop != null && !drop.isEmpty() && ThreadLocalRandom.current().nextDouble() <= chance) {
        e.drops().add(drop.copy());
        added++;
      }
    }

    addStat(killer, "hunter.big-game.big-game-slain", 1);
    xp(killer, getConfig().xpPerBigGameKill, "hunter:big-game:" + victim.type().path());

    Loc floor = GearRigs.floor(victim.location());
    Loc ground = floor == null ? victim.location() : floor;
    BlockStateRef soil = AdaptApi.platform().host().items().blockState(GearRigs.ground(victim.location(), DIRT));
    BlockStateRef bone = AdaptApi.platform().host().items().blockState(BONE_BLOCK);
    cue(ground, FxCue.of(HunterFidelity.CUE_BIG_GAME_FALL), FxPriority.TRANSITION, FxKind.AESTHETIC, killer, (FxEmitter emitter) -> {
      if (bone != null) {
        emitter.particle(Particles.blockCrack(bone), 8, 0D, 0.1D, 0D, 0.4D, 0D);
      }
      if (soil != null) {
        emitter.particle(Particles.blockCrack(soil), 6, 0D, 0.05D, 0D, 0.8D, 0D);
      }
      emitter.sound(Sounds.ENTITY_RAVAGER_STEP, 0.8F, 0.8F).sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.6F, 0.9F);
    });
  }

  @ConfigDescription("Deal bonus damage to and reap extra drops from large and boss-class mobs.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base bonus damage fraction versus big game for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageBase = 0.15;
    @ConfigDoc(value = "Bonus damage fraction gained across levels for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageFactor = 0.45;
    @ConfigDoc(value = "Base chance of one extra loot roll versus big game for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double extraDropChanceBase = 0.15;
    @ConfigDoc(value = "Extra loot roll chance gained across levels for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double extraDropChanceFactor = 0.45;
    @ConfigDoc(value = "Maximum extra loot roll chance for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxExtraDropChance = 0.75;
    @ConfigDoc(value = "Maximum bonus drops from one big-game kill for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int maxExtraDropsPerKill = 6;
    @ConfigDoc(value = "Xp granted per big-game kill for the Hunter Big Game Hunter adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBigGameKill = 45;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
