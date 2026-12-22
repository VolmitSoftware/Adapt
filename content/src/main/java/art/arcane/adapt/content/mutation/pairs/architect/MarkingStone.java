package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Hunter, third ability: a Brickbat that hits a mob marks it for you. It glows for you alone, a blood
 * trail starts on it and your Apex Predator or Predator Focus ramp on it opens several stacks up. Without a ramp, your
 * hits on the marked mob deal more instead. One mob is marked at a time.
 */
public final class MarkingStone extends PairAbility<MarkingStone.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/architect_marking_stone"), 340);
  private static final Id KEY = Id.adapt("architect/marking_stone");
  private static final int TICKS_PER_SECOND = 20;
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Mark> marks = playerState();

  /** The one mob a thrower has marked: its id, its runtime id for lifting the glow, when the mark ends, and whether a ramp opened. */
  record Mark(UUID target, int entityId, long untilMillis, boolean ramped) {
  }

  public MarkingStone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    BrickbatHits.onModded(KEY, this::seen);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().startStacksByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().fallbackBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().markMillis, 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null && hit.target() != null) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, hit);
    }
  }

  /** Your own melee on the marked mob, when no ramp opened for it, deals the fallback bonus. */
  @Handle(priority = EventPriority.NORMAL)
  public void onMelee(EntityDamageByEntityEvent e) {
    if (marks.isEmpty() || !(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Mark mark = marks.get(player.uuid());
    int level = getActiveLevel(player);
    if (mark == null || mark.ramped() || level <= 0 || !mark.target().equals(e.entity().uuid())) {
      return;
    }
    if (System.currentTimeMillis() > mark.untilMillis()) {
      marks.remove(player.uuid(), mark);
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().fallbackBonusByLevel, level)));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
    marks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BrickbatHits.Throw hit = context(BrickbatHits.Throw.class);
    PlayerRef player = use.player();
    if (hit == null || !(use.target() instanceof LivingRef target) || !target.isValid()) {
      return Outcome.MISSED;
    }
    boolean person = target instanceof PlayerRef;
    if (person ? !canDamageTarget(player, target) : !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    long now = System.currentTimeMillis();
    int ticks = (int) Math.max(1L, getConfig().markMillis * TICKS_PER_SECOND / 1000L);
    int stacks = byLevel(getConfig().startStacksByLevel, level);
    boolean ramped = !person && HunterRamp.openAt(player, target, stacks) > 0;
    if (ramped) {
      HunterRamp.floor(player, target.uuid(), stacks, now + getConfig().markMillis);
    }
    Mark previous = marks.put(player.uuid(), new Mark(target.uuid(), target.entityId(), now + getConfig().markMillis, ramped));
    if (previous != null && !previous.target().equals(target.uuid())) {
      ViewerGlowPort.current().unset(LAYER, previous.target(), previous.entityId(), player);
    }
    ViewerGlowPort.current().setFor(LAYER, target, player, SkillMaterial.HUNTER_BLOOD, ticks);
    trail(player, target);
    addStat(player, "architect.marking-stone.marked", 1);
    cue(FxAnchors.contact(target, player.location()), new FxCue(ArchitectDeclarations.Cues.MARKING_STONE,
            FxArgs.builder().id("block", hit.block()).integer("stacks", ramped ? stacks : 0).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
    return Outcome.QUIET;
  }

  private void trail(PlayerRef player, LivingRef target) {
    StalkersTrail stalker = owned(StalkersTrail.ID, StalkersTrail.class);
    if (stalker != null && stalker.refresh(player, target)) {
      return;
    }
    HunterBloodTrail blood = owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (blood != null && Parents.level(blood, player) > 0) {
      blood.start(player, target);
    }
  }

  @ConfigDescription("A Brickbat hit marks the mob for you: a private glow, a blood trail and a head start on your hunting ramp.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stacks your Apex Predator or Predator Focus ramp on the mob starts at, at levels 1, 2 and 3.", impact = "Higher values open the hunt harder.")
    int[] startStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage your hits on the marked mob deal when you hold no ramp, at levels 1, 2 and 3.", impact = "Higher values reward marking without a ramp.")
    double[] fallbackBonusByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "How long the mark, its glow and its ramp head start last, in milliseconds.", impact = "Higher values keep a mob marked longer.")
    long markMillis = 20_000L;
  }
}
