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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.api.declare.Declarations;

public class SwordsWhetstoneRitual extends SimpleAdaptation<SwordsWhetstoneRitual.Config> {
  public static final Id ID = Id.adapt("sword/whetstone_ritual");
  private static final Rgb SPARK = Rgb.of(0xFFE08A);
  private static final double STRENGTH_DAMAGE_PER_TIER = 3.0D;
  private static final Id GRINDSTONE = Id.minecraft("grindstone");
  public final Cooldowns ritualCooldown = cooldowns();
  public final Map<UUID, Long> sharpUntil = playerState();
  private final Map<UUID, Sharpness> sharpness = playerState();

  public SwordsWhetstoneRitual() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("grindstone"))
        .key("challenge_swords_whetstone_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_swords_whetstone_1000")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_whetstone_100", "swords.whetstone-ritual.rituals", 100, 400);
    registerMilestone("challenge_swords_whetstone_1000", "swords.whetstone-ritual.rituals", 1000, 1500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (getActiveLevel(player.player()) <= 0) {
      endRitual(player.player().uuid());
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      endRitual(player.uuid());
    }
  }

  private void endRitual(UUID player) {
    sharpness.remove(player);
    if (sharpUntil.remove(player) != null) {
      HudStatus.clear(player, this, HudGlyph.DURATION);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.DURABILITY, SwordPreferences.XP);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(sharpnessDamage(getBuffStrength(level)), 0), 1);
    statLore(v, Format.duration(getBuffDurationTicks(level) * 50D, 1), 2);
    statLore(v, String.valueOf(getConfig().durabilityCost), 3);
    statLore(v, String.valueOf(getConfig().xpCost), 4);
    statLore(v, Format.duration(getConfig().cooldownMillis, 1), 5);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND
        || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || e.clickedBlock() == null
        || !GRINDSTONE.equals(e.clickedBlock().type())) {
      return;
    }

    PlayerRef p = e.player();
    if (!p.isSneaking()) {
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    if (!ItemKinds.isSword(hand)) {
      return;
    }

    if (e.useBlock() == UseResult.DENY) {
      if (!ritualCooldown.isReady(p.uuid(), (long) getConfig().cooldownMillis)) {
        e.setCancelled(true);
      }
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    int duration = masterworked(p) ? getMasterworkDurationTicks(level) : getBuffDurationTicks(level);
    if (duration <= 0) {
      return;
    }

    long cooldown = (long) getConfig().cooldownMillis;
    if (!ritualCooldown.isReady(p.uuid(), cooldown)) {
      refuse(e, p, Text.key("adapt.sword.whetstone_ritual.ready_in")
          .withMarkup("time", Format.duration(ritualCooldown.remaining(p.uuid(), cooldown), 0)));
      return;
    }

    int xpCost = getConfig().xpCost;
    int durabilityCost = getConfig().durabilityCost;
    SwordPreferences.XpReserve xpReserve = preference(p, SwordPreferences.XP);
    if (!xpReserve.permits(p.level(), xpCost)) {
      refuse(e, p, Text.key("adapt.sword.whetstone_ritual.needs_levels").with("levels", xpReserve.needed(xpCost)));
      return;
    }
    SwordPreferences.Reserve reserve = preference(p, SwordPreferences.DURABILITY);
    if (!reserve.permits(hand, durabilityCost) || !applyDurabilityCost(hand, durabilityCost)) {
      int kept = Math.max(1, reserve.kept(AdaptApi.platform().host().items().maxDurability(hand.type())));
      refuse(e, p, Text.key("adapt.sword.whetstone_ritual.needs_durability").with("durability", durabilityCost + kept));
      return;
    }

    e.setCancelled(true);
    p.inventory().setMainHand(hand);
    p.giveExpLevels(-xpCost);
    ritualCooldown.mark(p.uuid(), cooldown);

    sharpUntil.put(p.uuid(), System.currentTimeMillis() + (duration * 50L));
    sharpen(p, sharpnessDamage(getBuffStrength(level)), duration);
    HudStatus.duration(p.uuid(), this, System.currentTimeMillis(), duration * 50L);

    ritualFx(p, level);
    glint(p, (int) duration, 0);
    xp(p, getConfig().skillXpOnRitual);
    addStat(p, "swords.whetstone-ritual.rituals", 1);
  }

  private void refuse(PlayerInteractEvent e, PlayerRef p, Text reason) {
    e.setCancelled(true);
    HudStatus.show(p, TextFormat.RED + reason.resolve());
    fx(p.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
        .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.4F, 0.6F);
  }

  /** Gives the player's sword hits {@code damage} extra for {@code ticks}, replacing any sharpness running now. */
  public void sharpen(PlayerRef p, double damage, int ticks) {
    sharpness.put(p.uuid(), new Sharpness(damage, System.currentTimeMillis() + (Math.max(1, ticks) * 50L)));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e, ItemKinds::isSword);
    if (attack == null) {
      return;
    }
    Sharpness sharp = sharpness.get(attack.attacker().uuid());
    if (sharp != null && sharp.until() > System.currentTimeMillis()) {
      e.setDamage(e.damage() + sharp.damage());
    }
  }

  /** Whether the player's ritual sharpness is still running. */
  public boolean sharpened(PlayerRef p) {
    return sharpUntil.getOrDefault(p.uuid(), 0L) > System.currentTimeMillis();
  }

  /**
   * The moving edge glint a sharpened blade wears for {@code ticks}. {@code part} 0 is the sword, 1 the knuckles, 2
   * a pickaxe head.
   */
  public static boolean glint(PlayerRef p, int ticks, int part) {
    return FidelityKit.layer(p, SwordsDeclarations.LAYER_EDGE_GLINT, SPARK, part, ticks);
  }

  public void ritualFx(PlayerRef p, int level) {
    int sparks = 4 + (int) Math.round(getLevelPercent(level) * 6D);
    if (!Declarations.registered()) {
      ritualTimeline(p, sparks);
      return;
    }
    cue(p, new FxCue(SwordsDeclarations.CUE_WHET, FxArgs.builder().integer("sparks", sparks).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter ignored) -> {
        });
  }

  private void ritualTimeline(PlayerRef p, int sparks) {
    GearRigs.stroke(BrushPath.CUT, this, p.location().add(0, 1, 0), p.eyeLocation().direction(), 0.7, 0.2, GearRigs.STEEL, 12, FxKind.AESTHETIC, p,
        GearRigs.EVERYONE);
    timeline(p, FxKind.AESTHETIC, p)
        .duration(9)
        .priority(FxPriority.TRANSITION)
        .cullRadius(18D)
        .frame((f, tick, progress) -> {
          if (tick == 0) {
            f.chord(Sounds.BLOCK_GRINDSTONE_USE, 0.9F, 1.2F, Sounds.ITEM_AXE_STRIP, 0.5F, 1.5F);
          }
          if (tick == 4) {
            f.dustBurst(SPARK, sparks, 0.3D, 1.0F)
                .chord(Sounds.BLOCK_ANVIL_LAND, 0.3F, 1.8F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6F, 1.4F);
          }
        })
        .start();
  }

  public boolean applyDurabilityCost(ItemRef hand, int durabilityCost) {
    int max = AdaptApi.platform().host().items().maxDurability(hand.type());
    if (max <= 0) {
      return true;
    }

    int next = hand.damage() + durabilityCost;
    if (next >= max) {
      return false;
    }

    hand.setDamage(next);
    return true;
  }

  static int buffAmplifier(double strengthBase, double strengthPerLevel, int level) {
    return Math.max(0, (int) Math.round(strengthBase + (Math.max(0, level - 1) * strengthPerLevel)));
  }

  static int buffDurationTicks(double durationTicksBase, double durationTicksPerLevel, int level) {
    return Math.max(40, (int) Math.round(durationTicksBase + (Math.max(0, level - 1) * durationTicksPerLevel)));
  }

  public static double sharpnessDamage(int amplifier) {
    return STRENGTH_DAMAGE_PER_TIER * (amplifier + 1);
  }

  public int getBuffStrength(int level) {
    return buffAmplifier(getConfig().strengthBase, getConfig().strengthPerLevel, level);
  }

  public int getBuffDurationTicks(int level) {
    return buffDurationTicks(getConfig().durationTicksBase, getConfig().durationTicksPerLevel, level);
  }

  private int getMasterworkDurationTicks(int level) {
    return (int) Math.round(getBuffDurationTicks(level) * Math.max(1D, getConfig().masterworkDurationMultiplier));
  }

  @ConfigDescription("Sneak-right-click a grindstone with a sword to grind a temporary sharpness buff for durability and XP.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Sharpness tier at level 1, where 0 is Sharpness I.", impact = "Higher values start the buff at a higher Sharpness level.")
    double strengthBase = 0;
    @ConfigDoc(value = "Sharpness tiers added per level after the first.", impact = "Higher values add more Sharpness per level.")
    double strengthPerLevel = 1;
    @ConfigDoc(value = "Buff duration at level 1, in ticks.", impact = "Higher values keep the buff longer at level 1.")
    double durationTicksBase = 600;
    @ConfigDoc(value = "Buff duration added per level after the first, in ticks.", impact = "Higher values add more duration per level.")
    double durationTicksPerLevel = 600;
    @ConfigDoc(value = "Durability consumed from the sword per ritual.", impact = "Higher values wear the blade faster for each sharpening.")
    int durabilityCost = 15;
    @ConfigDoc(value = "Experience levels consumed per ritual.", impact = "Higher values make each sharpening cost more experience levels.")
    int xpCost = 2;
    @ConfigDoc(value = "Minimum delay between rituals in milliseconds.", impact = "Higher values force more downtime between sharpenings.")
    double cooldownMillis = 60000;
    @ConfigDoc(value = "Controls Skill Xp On Ritual for the Swords Whetstone Ritual adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skillXpOnRitual = 14;
    @ConfigDoc(value = "Masterwork: multiplies how long the sharpening lasts.", impact = "Higher values keep a masterworked edge longer; levels and durability are still paid.")
    double masterworkDurationMultiplier = 2D;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }

  private record Sharpness(double damage, long until) {
  }
}
