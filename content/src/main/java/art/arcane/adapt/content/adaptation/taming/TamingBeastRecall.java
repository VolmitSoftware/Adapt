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

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

public class TamingBeastRecall extends SimpleAdaptation<TamingBeastRecall.Config> {
  public static final Id ID = Id.adapt("tame/beast_recall");
  private static final Id LEAD = Id.minecraft("lead");
  private final TameRecall recall = new TameRecall(this, playerState(), (PlayerRef p) -> {
    xp(p, getConfig().xpOnRecall);
    addStat(p, "taming.beast-recall.recalls", 1);
  });

  public TamingBeastRecall() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.beast_recall");
    setIcon(Id.minecraft("lead"));
    setInterval(2200);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("lead"))
        .key("challenge_taming_recall_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("ender_pearl"))
            .key("challenge_taming_recall_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_taming_recall_100", "taming.beast-recall.recalls", 100, 300);
    registerMilestone("challenge_taming_recall_1k", "taming.beast-recall.recalls", 1000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.PETS, TamingPreferences.SITTING, TamingPreferences.HUNGER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getSearchRadius(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTicks(level) * 50D, 1), 2);
    if (getConfig().hungerCost > 0) {
      statLore(v, TextFormat.RED, "* ", getConfig().hungerCost, Text.key("adapt.taming.beast_recall.lore_cost_hunger"));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (!TameRecall.isRecallGesture(e)) {
      return;
    }

    PlayerRef p = e.player();
    int level = getActiveLevel(p, PlayerRef::isSneaking);
    if (level <= 0 || !LEAD.equals(p.inventory().mainHand().type())) {
      return;
    }
    TameRecall.Result result = recall(p, level);
    if (result == TameRecall.Result.RECALLED) {
      e.setCancelled(true);
    } else if (e.action() == InteractAction.RIGHT_CLICK_AIR) {
      result.explain(p);
    }
  }

  private TameRecall.Result recall(PlayerRef p, int level) {
    if (p.hasCooldown(LEAD)) {
      return TameRecall.Result.BUSY;
    }

    boolean masterwork = masterworked(p);
    int cooldownTicks = masterwork
        ? Math.max(1, (int) Math.round(getCooldownTicks(level) * getConfig().masterworkCooldownMultiplier))
        : getCooldownTicks(level);
    TameRecall.Tuning tuning = new TameRecall.Tuning(LEAD, getSearchRadius(level), getConfig().minRecallDistanceSquared,
        cooldownTicks, getConfig().hungerCost,
        TameRecall.candidateLimit(getConfig().maxCandidatesPerActivation),
        WhistleCall.pets(this, p, TameRecall.affectedLimit(getConfig().maxAffectedPerActivation)), WhistleCall.onPet(this, p));
    return recall.recall(p, level, tuning);
  }

  private double getSearchRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }

  private int getCooldownTicks(int level) {
    return Math.max(40, (int) Math.round(getConfig().cooldownTicksBase - (getLevelPercent(level) * getConfig().cooldownTicksFactor)));
  }

  static void recallFx(Adaptation<?> owner, PlayerRef p, Loc from, Loc safe) {
    PetFx.recall(owner, from, safe, TamingDeclarations.CUE_RECALL, p, (FxEmitter emitter) -> emitter
        .burst(Particles.REVERSE_PORTAL, 12, 0.3D)
        .particle(Particles.POOF, 1, 0, 0.2D, 0, 0.1D, 0.02D)
        .chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.45F, Sounds.ITEM_TRIDENT_RETURN, 0.4F, 1.6F));
    if (AnchorPort.current().available()) {
      return;
    }
    // The pet may leave from far beyond anyone who sees its arrival, so the arrival is its own cue at the landing spot.
    Fx.cue(owner, safe, new FxCue(TamingDeclarations.CUE_RECALL, FxArgs.builder().flag("arrive", true).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter emitter) -> {
          emitter.particle(Particles.VILLAGER_HAPPY, 4, 0, 0.5D, 0, 0.4D, 0)
              .chord(Sounds.ITEM_LEAD_BREAK, 0.6F, 1.2F, Sounds.ENTITY_WOLF_PANT, 0.6F, 1.3F);
          if (emitter.viewerCount() > 0) {
            NatureLooks.pawsRig(owner, safe, 0.3D, 1.0D, 16, FxKind.AESTHETIC, p);
          }
        });
  }

  @ConfigDescription("Sneak-right-click with a lead to recall your nearest tamed companion.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Radius Base for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 20;
    @ConfigDoc(value = "Controls Radius Factor for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 38;
    @ConfigDoc(value = "Controls Min Recall Distance Squared for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minRecallDistanceSquared = 9.0;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 420;
    @ConfigDoc(value = "Controls Cooldown Ticks Factor for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksFactor = 280;
    @ConfigDoc(value = "Controls Xp On Recall for the Taming Beast Recall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnRecall = 26;
    @ConfigDoc(value = "Food points consumed per beast recall.", impact = "Higher values make each recall cost more hunger; 0 disables the cost.")
    int hungerCost = 2;
    @ConfigDoc(value = "Maximum nearby tameable candidates inspected by one recall.", impact = "Lower values reduce dense-pet scheduling; values are clamped to an absolute maximum of 32.")
    int maxCandidatesPerActivation = 16;
    @ConfigDoc(value = "Maximum pets recalled by one activation.", impact = "This is hard-clamped to 1; set to 0 to disable recall effects without disabling the adaptation.")
    int maxAffectedPerActivation = 1;
    @ConfigDoc(value = "Masterwork: multiplier on the recall cooldown.", impact = "Lower values let the lead reposition a pet more often.")
    double masterworkCooldownMultiplier = 0.5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
