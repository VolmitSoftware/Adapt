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
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public class HunterLuck extends SimpleAdaptation<HunterLuck.Config> {
  public static final Id ID = Id.adapt("hunter/luck");
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id LUCK_EFFECT = Id.minecraft("luck");
  private static final Id UNLUCK_EFFECT = Id.minecraft("unluck");
  private static final Rgb LUCK_GOLD = new Rgb(255, 215, 0);
  private static final Id FISHING_ROD = Id.minecraft("fishing_rod");
  private static final Id LUCK_OF_THE_SEA = Id.minecraft("luck_of_the_sea");
  private static final Id FOX_SNIFF = Id.minecraft("entity.fox.sniff");
  /** Catches only the vanilla treasure pool gives; a fishing rod counts only when enchanted, as junk rods never are. */
  private static final Set<Id> TREASURE = Set.of(Id.minecraft("name_tag"), Id.minecraft("saddle"),
      Id.minecraft("nautilus_shell"), Id.minecraft("enchanted_book"), Id.minecraft("bow"), FISHING_ROD);
  private static final double FISH_WEIGHT = 85D;
  private static final double FISH_QUALITY = -1D;
  private static final double JUNK_WEIGHT = 10D;
  private static final double JUNK_QUALITY = -2D;
  private static final double TREASURE_WEIGHT = 5D;
  private static final double TREASURE_QUALITY = 2D;
  private final Cooldowns fxCooldown = cooldowns();
  public final Map<UUID, Long> luckUntil = playerState();
  private final Map<UUID, Long> unluckUntil = playerState();

  public HunterLuck() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("tadpole_bucket"));
    setInterval(9644);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("emerald"))
        .key("challenge_hunter_luck_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_hunter_luck_200", "hunter.luck.activations", 200, 300);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (getActiveLevel(player.player()) <= 0) {
      AdaptAttributeService.get().remove(player.player(), getId().toString(), "luck", Attributes.LUCK);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.hunter.luck.lore1").resolve());
    statLore(v, level, 2);
    statLore(v, TextFormat.RED, "- ", HunterStruck.penaltyLevel(getConfig().baseHungerFromLevel, level), 3);
    statLore(v, TextFormat.GRAY, "* ", level, 4);
    statLore(v, TextFormat.GRAY, "* ", level, 5);
    statLore(v, TextFormat.GRAY, "- ", level, TextFormat.RED, Text.key("adapt.hunter.penalty.lore1"));

  }


  @Handle
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !isAdaptableDamageCause(e) || !HunterStruck.landed(e)) {
      return;
    }

    if (!preference(p, HunterPreferences.RESERVE).permits(p.foodLevel())) {
      return;
    }
    int level = HunterStruck.raised(this, p, getActiveLevel(p));
    if (level <= 0
        || (AdaptApi.settings().hungerEffectPausesHunterAdaptations()
        && p.hasEffect(HUNGER))) {
      return;
    }

    if (!getConfig().useConsumable) {
      if (p.foodLevel() == 0) {
        starvePenalty(p, level);
      } else if (applyLuckBuff(p, level)) {
        addPotionStacks(p, HUNGER, getConfig().baseHungerFromLevel - costLevel(level),
            getConfig().baseHungerDuration * costLevel(level), getConfig().stackHungerPenalty);
        recordActivation(p);
      }
      return;
    }

    Id material = HunterConsumables.resolve(getConfig().consumable);
    if (material == null) {
      return;
    }
    if (!p.inventory().contains(material, 1)) {
      starvePenalty(p, level);
      return;
    }
    if (!canApplyLuckBuff(p, level) || !activateWithConsumable(p, material, level)) {
      return;
    }
    recordActivation(p);
  }

  private boolean activateWithConsumable(PlayerRef p, Id material, int level) {
    AtomicBoolean defaultApplied = new AtomicBoolean();
    AbilityCharge charge = payItemCostDeferred(p, "consumable", AdaptApi.platform().host().items().create(material), 1, () -> {
      if (!p.inventory().contains(material, 1) || !applyLuckBuff(p, level)) {
        return false;
      }
      p.inventory().removeItem(material, 1);
      defaultApplied.set(true);
      return true;
    });
    if (!charge.allowed()) {
      return false;
    }
    if (defaultApplied.get()) {
      settleCost(charge.activationId());
      return true;
    }
    if (!applyLuckBuff(p, level)) {
      refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return false;
    }
    settleCost(charge.activationId());
    return true;
  }

  /**
   * A treasure catch while Hunter's Luck is on: luck moves weight from the fish and junk pools to treasure, so the catch
   * is credited to Hunter's Luck with the chance that the roll would not have been treasure without its bonus.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerFishEvent e) {
    if (e.isCancelled() || e.state() != PlayerFishEvent.State.CAUGHT_FISH || !(e.caught() instanceof ItemEntityRef caught)
        || !treasure(caught.item())) {
      return;
    }
    PlayerRef p = e.player();
    AttributeMod bonus = p.modifier(Attributes.LUCK, AdaptAttributeService.get().modifierKey(getId().toString(), "luck"));
    if (bonus == null || bonus.amount() <= 0D) {
      return;
    }
    double attribute = p.attributeValue(Attributes.LUCK);
    double luck = (Double.isNaN(attribute) ? bonus.amount() : attribute) + rodLuck(p);
    if (ThreadLocalRandom.current().nextDouble() < luckShare(luck, bonus.amount())) {
      luckyCatchFx(p, caught);
    }
  }

  static boolean treasure(ItemRef item) {
    return item != null && !item.isEmpty() && TREASURE.contains(item.type())
        && (!FISHING_ROD.equals(item.type()) || !item.enchantments().isEmpty());
  }

  /** Luck of the Sea on the rod that cast, which the hook adds to the player's luck. */
  private static int rodLuck(PlayerRef p) {
    ItemRef main = p.inventory().mainHand();
    ItemRef rod = main != null && FISHING_ROD.equals(main.type()) ? main : p.inventory().offHand();
    return rod == null || rod.isEmpty() ? 0 : rod.enchantmentLevel(LUCK_OF_THE_SEA);
  }

  /** The chance a treasure catch at {@code luck} would not have been treasure without {@code bonus} of it. */
  static double luckShare(double luck, double bonus) {
    double with = treasureChance(luck);
    return with <= 0D ? 0D : Math.max(0D, 1D - (treasureChance(luck - bonus) / with));
  }

  static double treasureChance(double luck) {
    double treasure = poolWeight(TREASURE_WEIGHT, TREASURE_QUALITY, luck);
    double total = treasure + poolWeight(JUNK_WEIGHT, JUNK_QUALITY, luck) + poolWeight(FISH_WEIGHT, FISH_QUALITY, luck);
    return total <= 0D ? 0D : treasure / total;
  }

  private static double poolWeight(double weight, double quality, double luck) {
    return Math.max(0D, Math.floor(weight + (quality * luck)));
  }

  /** A bone-white glint rides the lucky catch in, and the action bar names it. */
  private void luckyCatchFx(PlayerRef p, ItemEntityRef caught) {
    Fx.cue(this, caught, FxCue.of(HunterFidelity.CUE_LUCK_FIND), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.dustBurst(SkillMaterial.HUNTER_BONE, 3, 0.15D, 0.8F).sound(FOX_SNIFF, 0.6F, 1.0F));
    Id item = caught.item().type();
    HudStatus.show(p, this, Text.key("adapt.hunter.luck.lucky_catch")
        .withMarkup("item", "<lang:item." + item.namespace() + "." + item.path() + ">"));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    luckUntil.remove(e.player().uuid());
    HudStatus.clear(e.player().uuid(), this, HudGlyph.DURATION);
    unluckUntil.remove(e.player().uuid());
  }

  private boolean canApplyLuckBuff(PlayerRef p, int level) {
    if (p.hasEffect(LUCK_EFFECT)) {
      return false;
    }

    boolean stackBuff = getConfig().stackBuff;
    long now = System.currentTimeMillis();
    Long until = luckUntil.get(p.uuid());
    long remainingTicks = until == null ? 0L : Math.max(0L, (until - now) / 50L);
    if (remainingTicks > 0L && !stackBuff && !masterworked(p)) {
      return false;
    }

    return buffDurationTicks(getConfig().baseEffectbyLevel, level, remainingTicks, stackBuff) > 0L;
  }

  private boolean applyLuckBuff(PlayerRef p, int level) {
    if (!canApplyLuckBuff(p, level)) {
      return false;
    }

    boolean stackBuff = getConfig().stackBuff;
    long now = System.currentTimeMillis();
    Long until = luckUntil.get(p.uuid());
    long remainingTicks = until == null ? 0L : Math.max(0L, (until - now) / 50L);
    long durationTicks = buffDurationTicks(getConfig().baseEffectbyLevel, level, remainingTicks, stackBuff);
    AdaptAttributeService.get().applyTimed(p, getId().toString(), "luck", Attributes.LUCK, luckBonus(level), AttributeOperation.ADD_VALUE, durationTicks);
    luckUntil.put(p.uuid(), now + (durationTicks * 50L));
    HudStatus.duration(p.uuid(), this, now, durationTicks * 50L);
    return true;
  }

  private void recordActivation(PlayerRef p) {
    addStat(p, "hunter.luck.activations", 1);
    activateFx(p);
  }

  private void starvePenalty(PlayerRef p, int level) {
    if (getConfig().poisonPenalty) {
      addPotionStacks(p, POISON, getConfig().basePoisonFromLevel - costLevel(level),
          getConfig().baseHungerDuration, getConfig().stackPoisonPenalty);
      applyUnluckPenalty(p, level);
    }
    starveFx(p);
  }

  private void applyUnluckPenalty(PlayerRef p, int level) {
    if (p.hasEffect(UNLUCK_EFFECT)) {
      return;
    }

    boolean stackPenalty = getConfig().stackPoisonPenalty;
    long now = System.currentTimeMillis();
    Long until = unluckUntil.get(p.uuid());
    long remainingTicks = until == null ? 0L : Math.max(0L, (until - now) / 50L);
    if (remainingTicks > 0L && !stackPenalty) {
      return;
    }

    long durationTicks = penaltyDurationTicks(getConfig().baseHungerDuration, remainingTicks, stackPenalty);
    if (durationTicks <= 0L) {
      return;
    }

    AdaptAttributeService.get().applyTimed(p, getId().toString(), "unluck", Attributes.LUCK,
        unluckAmount(getConfig().basePoisonFromLevel, costLevel(level)), AttributeOperation.ADD_VALUE, durationTicks);
    unluckUntil.put(p.uuid(), now + (durationTicks * 50L));
  }

  static double luckBonus(int level) {
    return level + 1.0D;
  }

  static double unluckAmount(int basePoisonFromLevel, int level) {
    return Math.min(0D, -(basePoisonFromLevel - level + 1.0D));
  }

  static long buffDurationTicks(int baseTicksPerLevel, int level, long remainingTicks, boolean stackBuff) {
    long base = (long) baseTicksPerLevel * level;
    if (base <= 0L) {
      return 0L;
    }
    return base + (stackBuff ? Math.max(0L, remainingTicks) : 0L);
  }

  static long penaltyDurationTicks(int baseTicks, long remainingTicks, boolean stackPenalty) {
    if (baseTicks <= 0) {
      return 0L;
    }
    return baseTicks + (stackPenalty ? Math.max(0L, remainingTicks) : 0L);
  }

  private void activateFx(PlayerRef p) {
    if (!fxCooldown.isReady(p.uuid(), 1200L)) {
      return;
    }
    fxCooldown.mark(p.uuid());
    Loc loc = p.location().add(0, 1.0D, 0);
    cue(loc, FxCue.of(HunterFidelity.CUE_LUCK), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> {
          Looks.gatherRig(this, p.location(), 0.8D, 1.4D, 10, LUCK_GOLD, FxKind.AESTHETIC, p);
          emitter.particle(Particles.GLOW, 2, 0, 0.12, 0, 0.09, 0.015)
              .chord(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1.3F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.9F);
        });
  }

  private void starveFx(PlayerRef p) {
    if (!fxCooldown.isReady(p.uuid(), 1200L)) {
      return;
    }
    fxCooldown.mark(p.uuid());
    FxPresets.failFizzle(this, p);
  }


  @ConfigDescription("Gain luck when struck, at the cost of hunger.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Use Consumable for the Hunter Luck adaptation.", impact = "True enables this behavior and false disables it.")
    boolean useConsumable = false;
    @ConfigDoc(value = "Controls Poison Penalty for the Hunter Luck adaptation.", impact = "True enables this behavior and false disables it.")
    boolean poisonPenalty = true;
    @ConfigDoc(value = "Controls Stack Hunger Penalty for the Hunter Luck adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackHungerPenalty = false;
    @ConfigDoc(value = "Controls Stack Poison Penalty for the Hunter Luck adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackPoisonPenalty = false;
    @ConfigDoc(value = "Controls Stack Buff for the Hunter Luck adaptation.", impact = "True enables this behavior and false disables it.")
    boolean stackBuff = false;
    @ConfigDoc(value = "Controls Base Effectby Level for the Hunter Luck adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseEffectbyLevel = 100;
    @ConfigDoc(value = "Controls Base Hunger From Level for the Hunter Luck adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseHungerFromLevel = 10;
    @ConfigDoc(value = "Controls Base Hunger Duration for the Hunter Luck adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseHungerDuration = 50;
    @ConfigDoc(value = "Controls Base Poison From Level for the Hunter Luck adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int basePoisonFromLevel = 6;
    @ConfigDoc(value = "Controls Consumable for the Hunter Luck adaptation.", impact = "Changing this alters the identifier or text used by the feature.")
    String consumable = "ROTTEN_FLESH";

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
