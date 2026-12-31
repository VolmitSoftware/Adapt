package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Stealth, third ability: in a one-on-one fight, Executioner's Edge, which Duelist's Verdict carries on
 * a mutated line, takes a creature you first struck unseen as a finishing target at a higher share of its health.
 */
public final class BlindSide extends PairAbility<BlindSide.Config> {
  /** Player to the targets they blindsided and until when; a mark is set once and never refreshed. */
  private static final int MARK_TICKS = 12;
  final Map<UUID, Map<UUID, Long>> marks = new ConcurrentHashMap<>();

  public BlindSide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(SwordsExecutionersEdge.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraThresholdByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    DuelistsVerdict verdict = SwordsKit.verdict();
    int level = getActiveLevel(player);
    if (level <= 0 || verdict == null || SwordsKit.level(player, SwordsExecutionersEdge.ID) <= 0) {
      return;
    }
    boolean unseen = Sightlines.unseen(player, target);
    boolean marked = marked(player, target);
    if (unseen && !marked) {
      marks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
          .put(target.uuid(), System.currentTimeMillis() + getConfig().markMillis);
      showMark(player, target);
    }
    if (verdict.finishing(target) || SwordDuels.countEngaged(player, SwordsKit.DUEL_RADIUS) != 1) {
      return;
    }
    double maxHealth = SwordDuels.maxHealth(target);
    double threshold = getConfig().executionThreshold + byLevel(getConfig().extraThresholdByLevel, level);
    if (maxHealth <= 0D || target.health() / maxHealth > threshold || !(unseen || marked)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID dead = e.entity().uuid();
    for (Map<UUID, Long> targets : marks.values()) {
      targets.remove(dead);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  /** The attacker's own sign that the unseen blow landed and the creature is now marked; no one else sees it. */
  private void showMark(PlayerRef player, LivingRef target) {
    double height = target.height() * 0.6D;
    double skin = target.width() * 0.5D + 0.02D;
    FxArgs args = FxArgs.builder()
        .entity("target", target.uuid())
        .number("height", height)
        .number("skin", skin)
        .build();
    FxAttach mark = Fx.attachOwn(this, player, new FxCue(SwordsPairCues.BLINDSIDE_MARK, args), FxKind.AESTHETIC);
    if (mark.active()) {
      AdaptApi.scheduler().runEntity(player, mark::end, MARK_TICKS);
      return;
    }
    Loc feet = target.location();
    Loc from = player.location();
    Vec3 toward = new Vec3(from.x() - feet.x(), 0D, from.z() - feet.z());
    Vec3 out = toward.lengthSquared() < 1.0E-6D ? Vec3.ZERO : toward.normalize().multiply(skin);
    Loc at = feet.add(out.x(), height, out.z());
    Fx.now(this, at, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.08D, 0D);
    SwordsPack.own(this, at, player, PackLook.VEIL_SMALL, SkillMaterial.STEALTH_SMOKE, 0.2D, 6);
  }

  private boolean marked(PlayerRef player, LivingRef target) {
    Map<UUID, Long> targets = marks.get(player.uuid());
    if (targets == null) {
      return false;
    }
    long now = System.currentTimeMillis();
    targets.values().removeIf((Long until) -> until < now);
    return targets.containsKey(target.uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    DuelistsVerdict verdict = SwordsKit.verdict();
    int verdictLevel = verdict == null ? 0 : verdict.getActiveLevel(use.player());
    if (hit == null || target == null || verdictLevel <= 0) {
      return Outcome.MISSED;
    }
    hit.setDamage(hit.damage() * (1D + verdict.getFinishingBonus(verdictLevel)));
    cue(target.location().add(0, 1, 0), SwordsExecutionersEdge.executeCue(false, Rgb.of(0x2A2A35), use.player().location().direction()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 10, 0.2D, 0.3D, 0.2D, 0.2D, 0D)
        .particle(Particles.SMOKE, 4, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("In a duel, Executioner's Edge takes a creature you first struck unseen at a higher health share.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of max health added to the finishing threshold at levels 1, 2 and 3.", impact = "Higher values let unseen finishing blows come in sooner.")
    double[] extraThresholdByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Executioner's Edge's own finishing threshold as a share of max health; keep it at Duelist's Verdict's value.", impact = "Higher values move the whole earlier window up.")
    double executionThreshold = 0.30D;
    @ConfigDoc(value = "Milliseconds a creature struck unseen stays blindsided.", impact = "Higher values keep the earlier finishing window open longer into the fight.")
    long markMillis = 8_000L;
  }
}
