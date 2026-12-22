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

package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.ability.DoubleJump;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.MovementXp;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityCatReflexes;
import art.arcane.adapt.content.adaptation.agility.AgilityFeatherfoot;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.AgilityKipUp;
import art.arcane.adapt.content.adaptation.agility.AgilityLadderSlide;
import art.arcane.adapt.content.adaptation.agility.AgilityMarathoner;
import art.arcane.adapt.content.adaptation.agility.AgilityRollLanding;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.Freerunner;
import art.arcane.adapt.content.adaptation.agility.LongStride;
import art.arcane.adapt.content.adaptation.agility.MomentumLine;
import art.arcane.adapt.content.adaptation.agility.blocks.AgilityFuel;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

public class SkillAgility extends SimpleSkill<SkillAgility.Config> {
  public static final Id ID = Id.adapt("agility");
  private final XpSource move = xpSource("move", Text.key("adapt.xp_guide.agility.move"));
  private final XpSource sprint = xpSource("sprint", Text.key("adapt.xp_guide.agility.move"));
  private final XpSource swim = xpSource("swim", Text.key("adapt.xp_guide.agility.move"));
  private final XpSource jump = xpSource("jump", Text.key("adapt.xp_guide.agility.move"));
  private final XpSource climb = xpSource("climb", Text.key("adapt.xp_guide.agility.move"));
  private final Map<UUID, Loc> lastPassivePositions = playerState();
  private final Map<UUID, Double> pendingMoveDistance = playerState();
  private final DoubleJump airJump = DoubleJump.create();
  /** Masterworked players who spent their air jump since they last touched ground or kicked off a wall. */
  private final Map<UUID, Boolean> airJumpSpent = playerState();
  private static final String FLOW_SLOT = "masterwork-flow";
  private static final long FLOW_REFRESH_MILLIS = 500L;
  /** Flow of each masterworked player. */
  private final Map<UUID, Flow> flows = playerState();

  public SkillAgility() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.AGILITY.primary());
    setInterval(975);
    setIcon(Id.minecraft("feather"));
    registerAdaptation(AgilityWindUp.ID, AgilityWindUp::new);
    registerAdaptation(AgilityWallJump.ID, AgilityWallJump::new);
    registerAdaptation(AgilitySuperJump.ID, AgilitySuperJump::new);
    registerAdaptation(AgilityArmorUp.ID, AgilityArmorUp::new);
    registerAdaptation(AgilityLadderSlide.ID, AgilityLadderSlide::new);
    registerAdaptation(AgilityRollLanding.ID, AgilityRollLanding::new);
    registerAdaptation(AgilitySlipstreamSlide.ID, AgilitySlipstreamSlide::new);
    registerAdaptation(AgilityAirDash.ID, AgilityAirDash::new);
    registerAdaptation(AgilityCatReflexes.ID, AgilityCatReflexes::new);
    registerAdaptation(AgilityFeatherfoot.ID, AgilityFeatherfoot::new);
    registerAdaptation(AgilityVault.ID, AgilityVault::new);
    registerAdaptation(AgilityMarathoner.ID, AgilityMarathoner::new);
    registerAdaptation(AgilityKipUp.ID, AgilityKipUp::new);
    registerMastery(LongStride.ID, Text.key("adapt.skill.agility.mastery.long_stride"), LongStride.MEMBERS,
        new Mastery.Voice(Sounds.ENTITY_HORSE_GALLOP, 0.7F));
    registerMastery(Freerunner.ID, Text.key("adapt.skill.agility.mastery.freerunner"), Freerunner.MEMBERS, Freerunner.CARRIERS,
        new Mastery.Voice(Sounds.BLOCK_LADDER_STEP, 0.84F));
    registerMastery(MomentumLine.ID, Text.key("adapt.skill.agility.mastery.momentum_line"), MomentumLine.MEMBERS,
        new Mastery.Voice(Sounds.ENTITY_PHANTOM_FLAP, 0.94F));
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.agility"), Text.key("adapt.mutated.adjective.agility"))
        .fuel(AgilityFuel::new)
        .upgrade(Slipstream.ID, Slipstream::new,
            List.of(AgilityWindUp.ID, AgilitySlipstreamSlide.ID, AgilityMarathoner.ID), Set.of())
        .toolUpgrade(Skyrunner.ID, Skyrunner::new,
            List.of(AgilityWallJump.ID, AgilitySuperJump.ID, AgilityAirDash.ID), Set.of())
        .upgrade(Untouchable.ID, Untouchable::new,
            List.of(AgilityCatReflexes.ID, AgilityRollLanding.ID, AgilityKipUp.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("entity.player.big_fall"), Id.minecraft("item.armor.equip_leather"),
            Id.minecraft("item.armor.equip_elytra"), Id.minecraft("block.wool.step")))
        .tint(Rgb.of(0x9cd86a))
        // Air Dash and Skyrunner's dash.
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("leather_boots"))
        .key("challenge_move_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("golden_boots"))
            .key("challenge_sprint_marathon")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_move_1k", "move", 1000, () -> getConfig().challengeMove1kReward);
    registerMilestone("challenge_sprint_marathon", "move.sprint", 42195, () -> getConfig().challengeSprintMarathonReward);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_boots")).key("challenge_sprint_dist_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_boots"))
            .key("challenge_sprint_dist_50k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_sprint_dist_5k", "move.sprint", 5000, () -> getConfig().challengeSprint5kReward);
    registerMilestone("challenge_sprint_dist_50k", "move.sprint", 50000, () -> getConfig().challengeSprint5kReward * 2);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("lily_pad")).key("challenge_agility_swim_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("heart_of_the_sea"))
            .key("challenge_agility_swim_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_swim_1k", "move.swim", 1000, () -> getConfig().challengeSprint5kReward);
    registerMilestone("challenge_agility_swim_10k", "move.swim", 10000, () -> getConfig().challengeSprint5kReward * 2);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("feather")).key("challenge_fly_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("elytra"))
            .key("challenge_fly_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_fly_1k", "move.fly", 1000, () -> getConfig().challengeSprint5kReward);
    registerMilestone("challenge_fly_10k", "move.fly", 10000, () -> getConfig().challengeSprint5kReward * 2);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("leather_leggings")).key("challenge_agility_sneak_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("iron_leggings"))
            .key("challenge_agility_sneak_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_sneak_500", "move.sneak", 500, () -> getConfig().challengeSprint5kReward);
    registerMilestone("challenge_agility_sneak_5k", "move.sneak", 5000, () -> getConfig().challengeSprint5kReward * 2);
    pulseLearners(this::getInterval, this::pulsePassiveXp);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.vehicle() != null) {
      lastPassivePositions.remove(p.uuid());
      pendingMoveDistance.remove(p.uuid());
      return;
    }
    Loc from = e.from();
    Loc to = e.to();
    if (to == null || !from.sameWorld(to)
        || (from.x() == to.x() && from.y() == to.y() && from.z() == to.z())) {
      return;
    }

    shouldReturnForPlayer(p, e, () -> {
      double distance = from.distance(to);
      if (!Double.isFinite(distance) || distance > 8D) {
        return;
      }
      PlayerProfile adaptPlayer = getPlayer(p);
      adaptPlayer.addStat("move", distance);

      if (p.isFlying() || p.isGliding()) {
        adaptPlayer.addStat("move.fly", distance);
        lastPassivePositions.remove(p.uuid());
        return;
      }

      if (p.isSneaking()) {
        adaptPlayer.addStat("move.sneak", distance);
      } else if (p.isSwimming()) {
        adaptPlayer.addStat("move.swim", distance);
      } else if (p.isSprinting()) {
        adaptPlayer.addStat("move.sprint", distance);
      }

      pendingMoveDistance.merge(p.uuid(), distance, Double::sum);
    });
  }

  /**
   * The masterwork perk: one jump in mid-air, on the double jump gesture. A Rift blink that claims the gesture for its
   * manual trigger keeps it, so this jump only fires for players whose blink is reactive, unlearned or turned off.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void onAirJump(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    UUID id = p.uuid();
    if (!masterworked(p)) {
      if (airJumpSpent.remove(id) != null) {
        airJump.reset(id);
      }
      return;
    }
    keepFlow(p, e);
    if (p.isOnGround()) {
      airJumpSpent.remove(id);
    }
    if (!airJump.update(p) || airJumpSpent.containsKey(id) || shouldReturnForPlayer(p)
        || RiftBlink.ownsManualTrigger(p)) {
      return;
    }
    airJumpSpent.put(id, true);
    flow(p, "air-jump");
    AgilityHighJump.airJump(p, getConfig().masterworkAirJumpHeight);
    fx(p.location(), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
        .burst(Particles.CLOUD, 6, 0.15D)
        .sound(Sounds.ENTITY_PHANTOM_FLAP, 0.5F, 1.4F);
  }

  /** Counts an Agility move toward the player's Flow; nothing unless the source's skill is masterworked. */
  public static void flow(Adaptation<?> source, PlayerRef p, String move) {
    if (source.getSkill() instanceof SkillAgility agility) {
      agility.flow(p, move);
    }
  }

  /** The cooldown an Agility move runs for the player: none at full Flow. */
  public static long flowCooldown(Adaptation<?> source, PlayerRef p, long cooldownMillis) {
    return source.getSkill() instanceof SkillAgility agility && agility.flowStacks(p) >= agility.flowCap(p)
        ? 0L : cooldownMillis;
  }

  /**
   * The masterwork perk: a move different from the last one, made within the Flow window, adds a stack. Each stack
   * speeds the player up, and the same move again only keeps the Flow going.
   */
  public void flow(PlayerRef p, String move) {
    if (!masterworked(p)) {
      return;
    }
    long now = System.currentTimeMillis();
    Flow before = flowStacks(p) > 0 ? flows.get(p.uuid()) : null;
    int max = Math.max(1, flowCap(p));
    int stacks = before == null ? 1
        : before.move().equals(move) || now - before.movedAt() > flowMillis(p) ? before.stacks()
        : Math.min(max, before.stacks() + 1);
    flows.put(p.uuid(), new Flow(move, stacks, now, now, 0L));
    refreshFlowSpeed(p, now);
    if (before == null || stacks > before.stacks()) {
      fx(p.location().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
          .particle(Particles.CLOUD, stacks, 0, 0, 0, 0.2D, 0.02D)
          .sound(stacks >= max ? Sounds.BLOCK_AMETHYST_BLOCK_CHIME : Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5F, 0.9F + (0.2F * stacks));
    }
  }

  /** The player's live Flow stacks; 0 without Flow. */
  public int flowStacks(PlayerRef player) {
    Flow flow = flows.get(player.uuid());
    return flow == null || System.currentTimeMillis() - flow.activeAt() > flowMillis(player) ? 0 : flow.stacks();
  }

  /** Keeps a moving player's Flow alive, and ends the Flow of one who stood still past the window. */
  private void keepFlow(PlayerRef p, PlayerMoveEvent e) {
    Flow flow = flows.get(p.uuid());
    if (flow == null) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now - flow.activeAt() > flowMillis(p)) {
      endFlow(p);
      return;
    }
    if (e.changedPosition() && p.vehicle() == null) {
      flows.put(p.uuid(), new Flow(flow.move(), flow.stacks(), flow.movedAt(), now, flow.speedUntil()));
      refreshFlowSpeed(p, now);
    }
  }

  /** Renews the Flow speed so it lapses one window after the player's last step. */
  private void refreshFlowSpeed(PlayerRef p, long now) {
    Flow flow = flows.get(p.uuid());
    long window = Math.max(50L, flowMillis(p));
    if (flow == null || flow.speedUntil() - now > window - FLOW_REFRESH_MILLIS) {
      return;
    }
    AdaptAttributeService.get().applyTimed(p, getId().toString(), FLOW_SLOT, Attributes.MOVEMENT_SPEED,
        flow.stacks() * getConfig().masterworkFlowSpeedPerStack, AttributeOperation.ADD_MULTIPLIED_TOTAL, window / 50L);
    flows.put(p.uuid(), new Flow(flow.move(), flow.stacks(), flow.movedAt(), flow.activeAt(), now + window));
  }

  /** Most Flow stacks the player can hold: more with the capstone. */
  private int flowCap(PlayerRef p) {
    return capstone(p) ? getConfig().capstoneFlowStacks : getConfig().masterworkFlowStacks;
  }

  /** The player's Flow window: longer with the capstone. */
  private long flowMillis(PlayerRef p) {
    return capstone(p) ? getConfig().capstoneFlowMillis : getConfig().masterworkFlowMillis;
  }

  private void endFlow(PlayerRef p) {
    if (flows.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), FLOW_SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  /** A Flow: the last move, the stacks, when that move was made, when the player last stepped, when the speed lapses. */
  private record Flow(String move, int stacks, long movedAt, long activeAt, long speedUntil) {
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("time", Format.duration((double) getConfig().masterworkFlowMillis, 0),
        "stacks", String.valueOf(getConfig().masterworkFlowStacks),
        "speed", Format.pc(getConfig().masterworkFlowSpeedPerStack, 0));
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    if (LongStride.ID.equals(mastery)) {
      return Map.of("time", Format.duration((double) getConfig().masteryLongStrideMillis, 0));
    }
    for (Adaptation<?> adaptation : getAdaptations()) {
      if (Freerunner.ID.equals(mastery) && adaptation instanceof AgilityWallJump wallJump) {
        return Map.of("grabs", String.valueOf(wallJump.getFreerunnerGrabs()));
      }
      if (MomentumLine.ID.equals(mastery) && adaptation instanceof AgilityAirDash dash) {
        return Map.of("dashes", String.valueOf(dash.getMomentumLineCharges()),
            "refund", String.valueOf(dash.getMomentumLineRefund()));
      }
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("stacks", String.valueOf(getConfig().capstoneFlowStacks),
        "base_stacks", String.valueOf(getConfig().masterworkFlowStacks),
        "time", Format.duration((double) getConfig().capstoneFlowMillis, 0),
        "base_time", Format.duration((double) getConfig().masterworkFlowMillis, 0));
  }

  /** Milliseconds Long Stride keeps a run's speed and plating after the sprint stops. */
  public long getLongStrideMillis() {
    return getConfig().masteryLongStrideMillis;
  }

  /** Gives the air jump back; Wall Jump calls it on each masterworked kick. */
  public void rearmAirJump(PlayerRef p) {
    airJumpSpent.remove(p.uuid());
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    airJumpSpent.remove(player.uuid());
    airJump.reset(player.uuid());
    endFlow(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent event) {
    lastPassivePositions.remove(event.player().uuid());
    pendingMoveDistance.remove(event.player().uuid());
    airJump.restart(event.player().uuid());
  }

  @Override
  public void unregister() {
    super.unregister();
  }

  private void pulsePassiveXp(PlayerRef player, long elapsedMillis) {
    long cadenceMillis = Math.max(50L, getInterval());
    shouldReturnForPlayer(player, () -> {
      Loc current = player.location();
      Loc previous = lastPassivePositions.put(player.uuid(), current);
      Double moved = pendingMoveDistance.remove(player.uuid());
      if (player.vehicle() != null || player.isFlying() || player.isGliding()
          || !MovementXp.moved(previous, current)) {
        return;
      }
      if (moved != null) {
        move.awardSilent(player, getConfig().moveXpPassive * moved);
      }
      double cadenceScale = (double) elapsedMillis / cadenceMillis;
      if (player.isSprinting() && !player.isFlying() && !player.isSwimming() && !player.isSneaking()) {
        sprint.awardSilent(player, getConfig().sprintXpPassive * cadenceScale);
      }

      if (player.isSwimming() && !player.isFlying() && !player.isSprinting() && !player.isSneaking()) {
        swim.awardSilent(player, getConfig().swimXpPassive * cadenceScale);
      }

      if (!player.isOnGround() && player.velocity().y() > 0D && !player.isFlying() && !player.isSneaking()) {
        jump.awardSilent(player, getConfig().jumpXpPassive * cadenceScale);
      }

      if (player.isClimbing() && !player.isFlying() && !player.isSneaking()) {
        climb.awardSilent(player, getConfig().climbXpPassive * cadenceScale);
      }
    });
  }



  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Challenge Move1k Reward for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeMove1kReward = 500;
    @ConfigDoc(value = "Controls Challenge Sprint5k Reward for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeSprint5kReward = 2000;
    @ConfigDoc(value = "Controls Challenge Sprint Marathon Reward for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeSprintMarathonReward = 6500;
    @ConfigDoc(value = "Controls Sprint Xp Passive for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sprintXpPassive = 1.05;
    @ConfigDoc(value = "Controls Swim Xp Passive for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double swimXpPassive = 0.4;
    @ConfigDoc(value = "Controls Jump Xp Passive for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double jumpXpPassive = 0.3;
    @ConfigDoc(value = "Controls Climb Xp Passive for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double climbXpPassive = 0.8;
    @ConfigDoc(value = "Controls Move Xp Passive for the Agility skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double moveXpPassive = 0.15;
    @ConfigDoc(value = "Apex in blocks of the masterwork air jump, measured from where it is pressed.", impact = "Higher values make the mid-air jump rise further.")
    double masterworkAirJumpHeight = 1.25;
    @ConfigDoc(value = "Masterwork: milliseconds a different Agility move has to follow the last to add a Flow stack, and how long Flow outlasts the player's last step.", impact = "Higher values make Flow easier to build and keep.")
    long masterworkFlowMillis = 3000L;
    @ConfigDoc(value = "Masterwork: most Flow stacks; at this many, Agility moves have no cooldown.", impact = "Higher values take more different moves to reach full Flow.")
    int masterworkFlowStacks = 5;
    @ConfigDoc(value = "Masterwork: share of move speed each Flow stack adds.", impact = "Higher values make Flow faster.")
    double masterworkFlowSpeedPerStack = 0.06D;
    @ConfigDoc(value = "Long Stride Mastery: milliseconds Wind Up's built-up speed and Armor-Up's plating outlast a stopped sprint.", impact = "Higher values forgive longer pauses in a run.")
    long masteryLongStrideMillis = 2000L;
    @ConfigDoc(value = "Capstone: most Flow stacks; at this many, Agility moves have no cooldown.", impact = "Higher values take more different moves to reach full Flow and give more speed at full Flow.")
    int capstoneFlowStacks = 7;
    @ConfigDoc(value = "Capstone: milliseconds a different Agility move has to follow the last to add a Flow stack, and how long Flow outlasts the player's last step.", impact = "Higher values make Flow easier to build and keep.")
    long capstoneFlowMillis = 5000L;

    public Config() {
    }
  }
}
