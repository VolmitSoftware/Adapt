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

import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class TamingAlphasCommand extends SimpleAdaptation<TamingAlphasCommand.Config> {
  public static final Id ID = Id.adapt("tame/alphas_command");
  private final TamePackCommand pack = new TamePackCommand(this, cooldowns(), (PlayerRef p, LivingRef target, List<MobRef> pets, boolean sneaking) -> {
    addStat(p, "taming.alphas-command.commands", 1);
    xp(p, getConfig().xpPerCommand);
    if (masterworked(p) && getSkill() instanceof SkillTaming taming) {
      taming.holdBattleBond(p, getFocusTicks(getActiveLevel(p)));
    }
  });

  public TamingAlphasCommand() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.alphas_command");
    setIcon(Id.minecraft("bone"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_taming_command_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(ContentIds.itemOr(Id.minecraft("wolf_armor"), Id.minecraft("iron_horse_armor")))
            .key("challenge_taming_command_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_taming_command_250", "taming.alphas-command.commands", 250, 400);
    registerMilestone("challenge_taming_command_2500", "taming.alphas-command.commands", 2500, 1500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    pack.clear(player.player());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.PETS, TamingPreferences.TARGETS, TamingPreferences.BONES);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getCommandRange(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getFocusTicks(level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !p.isSneaking()) {
      return;
    }

    if (!TamePackCommand.BONE.equals(p.inventory().mainHand().type())) {
      return;
    }

    if (!(e.entity() instanceof LivingRef target)) {
      return;
    }
    TamePackCommand.Result result = pack.command(p, target, (int commandLevel) -> tuning(commandLevel, masterworked(p)));
    if (result == TamePackCommand.Result.COMMANDED) {
      e.setCancelled(true);
    } else {
      result.explain(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (!TamePackCommand.isCommandGesture(e.action(), e.hand())) {
      return;
    }

    PlayerRef p = e.player();
    if (p.isSneaking() && TamePackCommand.BONE.equals(p.inventory().mainHand().type()) && command(p)) {
      e.setCancelled(true);
    }
  }

  private boolean command(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    LivingRef target = pack.aim(p, getCommandRange(level));
    if (target == null) {
      return false;
    }
    TamePackCommand.Result result = pack.command(p, target, (int commandLevel) -> tuning(commandLevel, masterworked(p)));
    result.explain(p);
    return result == TamePackCommand.Result.COMMANDED;
  }

  /** Capstone: the death of an owner's mark heals every pet of their pack. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    for (PlayerRef owner : pack.commanders(e.entity().uuid())) {
      if (capstone(owner) && getSkill() instanceof SkillTaming taming) {
        AdaptApi.scheduler().runEntity(owner, () -> healPack(owner, taming.packMindRange(), taming.packMindHeal()));
      }
    }
  }

  private void healPack(PlayerRef owner, double range, double heal) {
    for (LivingRef pet : TamePets.near(owner, range)) {
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (pet.isValid() && !pet.isDead()) {
          pet.setHealth(Math.min(pet.maxHealth(), pet.health() + heal));
        }
      });
    }
  }

  /** The creature Alpha's Command currently marks for the owner's pack, or null. */
  public @Nullable LivingRef markedTarget(PlayerRef owner) {
    return pack.markedBy(owner.uuid());
  }

  /**
   * Sends the owner's pets within {@code radius} at {@code target} under Alpha's Command's target rules, spending no
   * bone and leaving its cooldown alone. Returns how many pets went; 0 when Alpha's Command is not loaded, the owner
   * has not learned it or the target is not a fair one.
   */
  public static int send(PlayerRef owner, LivingRef target, double radius) {
    if (!(AdaptApi.content().adaptation(ID).orElse(null) instanceof TamingAlphasCommand command) || !command.isEnabled()) {
      return 0;
    }
    List<MobRef> sent = new ArrayList<>();
    command.pack.command(owner, target, (int level) -> new TamePackCommand.Tuning(radius, command.getFocusTicks(level),
        command.getConfig().focusSpeedAmplifier, 0L, TamePackCommand.petLimit(command.getConfig().maxPets), false, 0D), sent);
    return sent.size();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pack.clear(e.player());
  }

  @Override
  public void unregister() {
    if (pack.close()) {
      super.unregister();
    }
  }

  private TamePackCommand.Tuning tuning(int level, boolean masterwork) {
    int amplifier = getConfig().focusSpeedAmplifier + (masterwork ? getConfig().masterworkFocusAmplifierBonus : 0);
    SkillTaming taming = masterwork && getSkill() instanceof SkillTaming skill ? skill : null;
    if (taming == null) {
      return new TamePackCommand.Tuning(getCommandRange(level), getFocusTicks(level), amplifier,
          getConfig().commandCooldownMillis, TamePackCommand.petLimit(getConfig().maxPets), !masterwork, 0D);
    }
    return new TamePackCommand.Tuning(Math.max(getCommandRange(level), taming.packMindRange()), getFocusTicks(level), amplifier,
        getConfig().commandCooldownMillis, TamePackCommand.everyPet(), false, taming.packMindLeap());
  }

  private double getCommandRange(int level) {
    return getConfig().commandRangeBase + (getLevelPercent(level) * getConfig().commandRangeFactor);
  }

  private int getFocusTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().focusTicksBase + (getLevelPercent(level) * getConfig().focusTicksFactor)));
  }

  /** The ping where the owner pointed, seen by the owner's capable client alone. */
  static void pingFx(Adaptation<?> owner, PlayerRef p, LivingRef target) {
    GuardFx.accent(owner, target, TamingDeclarations.CUE_COMMAND, FxArgs.builder().flag("ping", true).build(), p);
  }

  static void commandFx(Adaptation<?> owner, PlayerRef p, Loc origin) {
    GuardFx.cue(owner, origin, TamingDeclarations.CUE_COMMAND, FxArgs.EMPTY, FxPriority.COMBAT, p,
        (FxEmitter emitter) -> {
          NatureLooks.pawsRig(owner, origin, 0.6D, 1.6D, 18, FxKind.AESTHETIC, p);
          emitter.chord(Sounds.ENTITY_WOLF_GROWL, 0.8F, 0.9F, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.7F);
        });
  }

  static void focusFx(Adaptation<?> owner, PlayerRef p, LivingRef pet) {
    GuardFx.cue(owner, pet, TamingDeclarations.CUE_GROWL, FxArgs.EMPTY, FxPriority.COMBAT, p,
        (FxEmitter emitter) -> emitter
            .burst(Particles.CRIT, 4, 0.25D)
            .sound(Sounds.ENTITY_WOLF_GROWL, 0.6F, 1.2F));
  }

  @ConfigDescription("Sneak-left-click a target while holding a bone to make your nearby pets focus it.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Command Range Base for the Taming Alpha's Command adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double commandRangeBase = 8.0;
    @ConfigDoc(value = "Controls Command Range Factor for the Taming Alpha's Command adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double commandRangeFactor = 12.0;
    @ConfigDoc(value = "Controls Focus Ticks Base for the Taming Alpha's Command adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double focusTicksBase = 60;
    @ConfigDoc(value = "Controls Focus Ticks Factor for the Taming Alpha's Command adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double focusTicksFactor = 120;
    @ConfigDoc(value = "Amplifier of the speed and strength focus buff applied to commanded pets.", impact = "Higher values give commanded pets a stronger pursuit buff.")
    int focusSpeedAmplifier = 0;
    @ConfigDoc(value = "Masterwork: extra focus buff tiers for commanded pets; commands also spend no bone.", impact = "Higher values give masterworked commands a stronger pursuit buff.")
    int masterworkFocusAmplifierBonus = 1;
    @ConfigDoc(value = "Cooldown in milliseconds between commands.", impact = "Higher values reduce how often the pack can be re-commanded.")
    long commandCooldownMillis = 3000;
    @ConfigDoc(value = "Xp granted each time the pack is commanded.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerCommand = 12;
    @ConfigDoc(value = "Maximum pets commanded per activation, capped internally at 24.", impact = "Lower values reduce entity scheduling in very large packs.")
    int maxPets = 12;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
