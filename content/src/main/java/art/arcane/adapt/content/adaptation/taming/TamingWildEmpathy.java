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

package art.arcane.adapt.content.adaptation.taming;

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
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TamingWildEmpathy extends SimpleAdaptation<TamingWildEmpathy.Config> {
  public static final Id ID = Id.adapt("tame/wild_empathy");
  private static final Id WOLF = Id.minecraft("wolf");
  private static final Rgb CALM = Rgb.of(0x8FD16A);
  private static final Rgb BOND = Rgb.of(0xFFB35A);
  private static final Map<Id, Set<Id>> TAME_FOODS = Map.of(
      WOLF, Set.of(Id.minecraft("bone")),
      Id.minecraft("cat"), Set.of(Id.minecraft("cod"), Id.minecraft("salmon")),
      Id.minecraft("ocelot"), Set.of(Id.minecraft("cod"), Id.minecraft("salmon")),
      Id.minecraft("parrot"), Set.of(
          Id.minecraft("wheat_seeds"), Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"),
          Id.minecraft("beetroot_seeds"), Id.minecraft("torchflower_seeds"), Id.minecraft("pitcher_pod")));
  private static final Set<Id> PACIFIABLE_NEUTRALS = Set.of(WOLF, Id.minecraft("bee"), Id.minecraft("polar_bear"),
      Id.minecraft("llama"), Id.minecraft("trader_llama"), Id.minecraft("panda"), Id.minecraft("goat"));
  private final Cooldowns angerFxCd = cooldowns();

  public TamingWildEmpathy() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.wild_empathy");
    setIcon(Id.minecraft("dandelion"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("dandelion"))
        .key("challenge_taming_empathy_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("oxeye_daisy"))
            .key("challenge_taming_empathy_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_taming_empathy_100", "taming.wild-empathy.tames", 100, 400);
    registerMilestone("challenge_taming_empathy_1k", "taming.wild-empathy.tames", 1000, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.TAMING, TamingPreferences.PACIFY);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getTamingOdds(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.pc(getAngerResistance(level), 0), 2);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEntityEvent e) {
    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!(e.clicked() instanceof LivingRef target) || !target.has(EntityTrait.TAMEABLE) || animals().isTamed(target)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0 || !preferenceEnabled(p, TamingPreferences.TAMING)) {
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    if (!isTameFood(target.type(), hand.type())) {
      return;
    }

    if (Math.random() > getTamingOdds(level)) {
      return;
    }

    e.setCancelled(true);
    UUID ownerId = p.uuid();
    Id food = hand.type();
    AdaptApi.scheduler().runEntity(target, () -> forceTame(p, ownerId, target, food));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef p) || !isPacifiableNeutral(e.entity(), animals())) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0 || !preferenceEnabled(p, TamingPreferences.PACIFY)) {
      return;
    }

    if (!masterworked(p) && Math.random() > getAngerResistance(level)) {
      return;
    }

    e.setCancelled(true);
    if (e.entity() instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())) {
      mob.setTarget(null);
    }
    if (WOLF.equals(e.entity().type())) {
      animals().setAngry(e.entity(), false);
    }

    addStat(p, "taming.wild-empathy.angers-resisted", 1);
    if (angerFxCd.isReady(p.uuid(), 1500L)) {
      angerFxCd.mark(p.uuid());
      GuardFx.cue(this, e.entity().location().add(0, 0.6, 0), TamingDeclarations.CUE_CALM, FxArgs.builder().build(),
          FxPriority.AMBIENT, p, (FxEmitter fx) -> {
            NatureLooks.bloomRig(this, e.entity().location().add(0, e.entity().height() + 0.15D, 0), 0.3D, 14, CALM,
                FxKind.AESTHETIC, p);
            fx.sound(Sounds.ENTITY_VILLAGER_YES, 0.35F, 1.4F);
          });
    }
  }

  public void forceTame(PlayerRef p, UUID ownerId, LivingRef target, Id food) {
    if (!target.isValid() || target.isDead() || animals().isTamed(target)) {
      return;
    }

    if (!animals().tame(target, p)) {
      return;
    }

    if (WOLF.equals(target.type())) {
      animals().setAngry(target, false);
    }

    cue(target, new FxCue(TamingDeclarations.CUE_EMPATHY, FxArgs.EMPTY),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          NatureLooks.collarRig(this, target, 24, BOND, FxKind.AESTHETIC, p);
          fallback.burst(Particles.HEART, 4, 0.2D)
              .chord(Sounds.ENTITY_WOLF_PANT, 0.7F, 1.2F, Sounds.BLOCK_NOTE_BLOCK_BELL, 0.5F, 1.6F);
        });

    AdaptApi.scheduler().runEntity(p, () -> completeForcedTame(p, food, ownerId));
  }

  private void completeForcedTame(PlayerRef p, Id food, UUID ownerId) {
    if (!p.isOnline() || !p.uuid().equals(ownerId)) {
      return;
    }

    consumeOne(p, food);
    addStat(p, "taming.wild-empathy.tames", 1);
    xp(p, getConfig().xpPerTame);
  }

  private void consumeOne(PlayerRef p, Id food) {
    ItemRef current = p.inventory().mainHand();
    if (current == null || !food.equals(current.type()) || current.amount() <= 0) {
      return;
    }

    int amount = current.amount() - 1;
    if (amount <= 0) {
      p.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    } else {
      current.setAmount(amount);
      p.inventory().setMainHand(current);
    }
  }

  static boolean isPacifiableNeutral(EntityRef entity, AnimalOps animals) {
    if (entity.has(EntityTrait.TAMEABLE) && animals.isTamed(entity)) {
      return false;
    }
    return PACIFIABLE_NEUTRALS.contains(entity.type());
  }

  /** The chance Wild Empathy tames a {@code species} on a feeding by {@code player}; 0 when it cannot help. */
  public double tameChance(PlayerRef player, Id species) {
    int level = getActiveLevel(player);
    if (level <= 0 || !TAME_FOODS.containsKey(species) || !preferenceEnabled(player, TamingPreferences.TAMING)) {
      return 0D;
    }
    return getTamingOdds(level);
  }

  public boolean isTameFood(Id type, Id material) {
    Set<Id> foods = TAME_FOODS.get(type);
    return foods != null && foods.contains(material);
  }

  private static AnimalOps animals() {
    return AdaptApi.platform().host().animals();
  }

  public double getTamingOdds(int level) {
    return Math.min(getConfig().maxTamingOdds, getConfig().tamingOddsBase + (getLevelPercent(level) * getConfig().tamingOddsFactor));
  }

  private double getAngerResistance(int level) {
    return Math.min(getConfig().maxAngerResistance, getConfig().angerResistanceBase + (getLevelPercent(level) * getConfig().angerResistanceFactor));
  }


  @ConfigDescription("Taming succeeds more often, and neutral mobs are slower to anger at you.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Taming Odds Base for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double tamingOddsBase = 0.25;
    @ConfigDoc(value = "Controls Taming Odds Factor for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double tamingOddsFactor = 0.4;
    @ConfigDoc(value = "Controls Max Taming Odds for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxTamingOdds = 0.6;
    @ConfigDoc(value = "Controls Anger Resistance Base for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double angerResistanceBase = 0.3;
    @ConfigDoc(value = "Controls Anger Resistance Factor for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double angerResistanceFactor = 0.45;
    @ConfigDoc(value = "Controls Max Anger Resistance for the Taming Wild Empathy adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxAngerResistance = 0.75;
    @ConfigDoc(value = "Xp granted each time Wild Empathy forces a successful tame.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerTame = 60;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
