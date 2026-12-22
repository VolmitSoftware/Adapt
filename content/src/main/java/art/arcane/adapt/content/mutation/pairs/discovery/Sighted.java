package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.adaptation.hunter.HunterStrengthBuff;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Hunter, first ability: hold an Insight look on a mob to make it your quarry. You see it through
 * walls, it leaves a Stalker's Trail, and each hit you land on it fires your Struck boons for free, facing mobs only.
 */
public final class Sighted extends PairAbility<Sighted.Config> {
  static final Id CUE = Id.adapt("discovery/sighted");
  static final int MODE_MARK = 0;
  static final int MODE_BOON = 1;
  static final Id SPEED = Id.minecraft("speed");
  static final Id RESISTANCE = Id.minecraft("resistance");
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/discovery_sighted"), 450);
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Quarry> quarries = playerState();
  private final Map<UUID, Long> glances = playerState();
  private final Map<UUID, Boons> boons = playerState();

  public Sighted(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(glowRange(level), 0), 1);
    statLore(v, Format.duration(paceMillis(level), 2), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  private void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    Quarry quarry = quarries.get(player.uuid());
    if (quarry != null && (now >= quarry.until() || !quarry.target().isValid() || quarry.target().isDead())) {
      quarries.remove(player.uuid(), quarry);
      quarry = null;
    }
    if (level <= 0) {
      return;
    }
    if (quarry != null) {
      if (quarry.target().location().distance(player.location()) <= glowRange(level)) {
        ViewerGlowPort.current().setFor(LAYER, quarry.target(), player, SkillMaterial.HUNTER_BLOOD,
            getConfig().glowRefreshTicks);
      }
      return;
    }
    GazeTimer.Gaze look = gaze.look(player, getConfig().gazeRange);
    if (look == null || !markable(player, look.target())) {
      return;
    }
    Long glance = glances.get(player.uuid());
    boolean quick = glance != null && now < glance;
    if (!quick && look.heldMillis(System.currentTimeMillis()) < getConfig().markMillis) {
      return;
    }
    gaze.forget(player.uuid());
    glances.remove(player.uuid());
    fire(player, look.target(), null, false);
  }

  private boolean markable(PlayerRef player, LivingRef target) {
    return !(target instanceof PlayerRef) && target.isValid() && !target.isDead() && !TargetRules.claimed(target)
        && TargetRules.harmable(this, player, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().millis();
    long millis = getConfig().quarryMillis;
    quarries.put(player.uuid(), new Quarry(target, now + millis));
    ViewerGlowPort.current().setFor(LAYER, target, player, SkillMaterial.HUNTER_BLOOD, getConfig().glowRefreshTicks);
    StalkersTrail trail = owned(StalkersTrail.ID, StalkersTrail.class);
    if (trail != null && trail.isEnabled()) {
      trail.start(player, target, (int) (millis / 50L));
    }
    cue(target, new FxCue(CUE, FxArgs.builder().integer("mode", MODE_MARK).entity("viewer", player.uuid())
            .integer("ticks", (int) (millis / 50L)).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.only(player).dustBurst(SkillMaterial.DISCOVERY_GLINT, 6, 0.4D, 0.6F));
    addStat(player, "discovery.sighted.marked", 1);
    return Outcome.QUIET;
  }

  /** The quarry-only attack add, on any hit on a mob while a free boon runs; never on a player. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onAttack(EntityDamageByEntityEvent e) {
    if (boons.isEmpty() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    Boons live = attacker == null ? null : boons.get(attacker.uuid());
    if (live != null && live.until() > AdaptApi.clock().millis() && live.attack() > 0D) {
      e.setDamage(e.damage() + live.attack());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onHit(EntityDamageByEntityEvent e) {
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    if (attacker != null && e.entity() instanceof PlayerRef victim && !attacker.uuid().equals(victim.uuid())) {
      endPvp(attacker);
      endPvp(victim);
      return;
    }
    Quarry quarry = attacker == null ? null : quarries.get(attacker.uuid());
    if (quarry == null || !quarry.target().uuid().equals(e.entity().uuid())) {
      return;
    }
    int level = getActiveLevel(attacker);
    long now = AdaptApi.clock().millis();
    if (level <= 0 || now >= quarry.until() || now < quarry.readyAt()) {
      return;
    }
    long pace = paceMillis(level) * (TargetRules.isBoss(quarry.target()) ? getConfig().bossPaceMultiplier : 1L);
    quarries.put(attacker.uuid(), new Quarry(quarry.target(), quarry.until(), now + pace));
    if (fireFree(attacker, now)) {
      HudStatus.cooldown(attacker, this, pace);
      addStat(attacker, "discovery.sighted.boons", 1);
      cue(attacker, new FxCue(CUE, FxArgs.builder().integer("mode", MODE_BOON).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, attacker, (FxEmitter fx) -> fx
              .dustBurst(SkillMaterial.HUNTER_BLOOD, 8, 0.35D, 1.0F)
              .particle(Particles.CRIT, 3, 0D, 0.2D, 0D, 0.3D, 0D)
              .sound(Sounds.ENTITY_WOLF_GROWL, 0.3F, 1.2F));
    }
  }

  /**
   * Blood Frenzy's or the originals' Speed, Regeneration and Resistance with no Hunger, no Poison and no Hunger lockout,
   * and their attack bonus as a timed add read by {@link #onAttack}. False when the player holds no Struck boon.
   */
  boolean fireFree(PlayerRef player, long now) {
    int ticks = getConfig().boonTicks;
    BloodFrenzy frenzy = owned(BloodFrenzy.ID, BloodFrenzy.class);
    int frenzyLevel = frenzy == null || !frenzy.isEnabled() ? 0 : frenzy.getActiveLevel(player);
    int strength = frenzyLevel > 0 ? frenzyLevel : struck(HunterStrength.ID, player);
    int speed = frenzyLevel > 0 ? frenzyLevel : struck(HunterSpeed.ID, player);
    int regen = frenzyLevel > 0 ? frenzyLevel : struck(HunterRegen.ID, player);
    int resistance = frenzyLevel > 0 ? 0 : struck(HunterResistance.ID, player);
    if (strength + speed + regen + resistance <= 0) {
      return false;
    }
    if (speed > 0) {
      player.addEffect(EffectInstance.of(SPEED, ticks, HunterStruck.amplifier(speed)));
    }
    if (regen > 0) {
      player.addEffect(EffectInstance.of(HunterStruck.REGENERATION, ticks, HunterStruck.amplifier(regen)));
    }
    if (resistance > 0) {
      player.addEffect(EffectInstance.of(RESISTANCE, ticks, HunterStruck.amplifier(resistance)));
    }
    double attack = strength > 0 ? HunterStrengthBuff.strengthDamageBonus(strength) : 0D;
    boons.put(player.uuid(), new Boons(now + ticks * 50L, attack, speed > 0, regen > 0));
    return true;
  }

  private int struck(Id id, PlayerRef player) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(id).orElse(null);
    return adaptation == null || !adaptation.isEnabled() ? 0 : Math.max(0, adaptation.getActiveLevel(player));
  }

  private void endPvp(PlayerRef player) {
    Boons live = boons.remove(player.uuid());
    if (live == null || live.until() <= AdaptApi.clock().millis()) {
      return;
    }
    if (live.speed()) {
      player.removeEffect(SPEED);
    }
    if (live.regen()) {
      player.removeEffect(HunterStruck.REGENERATION);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (quarries.isEmpty()) {
      return;
    }
    UUID dead = e.entity().uuid();
    long now = AdaptApi.clock().millis();
    for (Map.Entry<UUID, Quarry> entry : quarries.entrySet()) {
      if (entry.getValue().target().uuid().equals(dead) && quarries.remove(entry.getKey(), entry.getValue())) {
        glances.put(entry.getKey(), now + getConfig().glanceWindowMillis);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  @Nullable LivingRef quarry(PlayerRef player) {
    Quarry quarry = quarries.get(player.uuid());
    return quarry == null ? null : quarry.target();
  }

  double glowRange(int level) {
    return Math.max(1D, byLevel(getConfig().glowRangeByLevel, level));
  }

  long paceMillis(int level) {
    return Math.max(50L, byLevel(getConfig().paceMillisByLevel, level));
  }

  private record Quarry(LivingRef target, long until, long readyAt) {
    Quarry(LivingRef target, long until) {
      this(target, until, 0L);
    }
  }

  private record Boons(long until, double attack, boolean speed, boolean regen) {
  }

  @ConfigDescription("Look at a mob to mark it as your quarry: you see it through walls and your hits on it fire your Struck boons for free.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you hold the look to mark a quarry, in milliseconds.", impact = "Lower values mark faster.")
    long markMillis = 750L;
    @ConfigDoc(value = "Farthest a mob can be marked from, in blocks.", impact = "Higher values mark from farther away.")
    double gazeRange = 32D;
    @ConfigDoc(value = "How long a quarry stays marked, in milliseconds.", impact = "Higher values keep the quarry longer.")
    long quarryMillis = 60_000L;
    @ConfigDoc(value = "How long after a quarry dies a single glance marks the next one, in milliseconds.", impact = "Higher values keep the quick mark open longer.")
    long glanceWindowMillis = 15_000L;
    @ConfigDoc(value = "How far the quarry is seen through walls at levels 1, 2 and 3, in blocks.", impact = "Higher values show it from farther away.")
    double[] glowRangeByLevel = {48D, 64D, 96D};
    @ConfigDoc(value = "Shortest gap between boon triggers at levels 1, 2 and 3, in milliseconds.", impact = "Lower values fire boons more often.")
    long[] paceMillisByLevel = {1500L, 1250L, 1000L};
    @ConfigDoc(value = "How many times longer the gap is when the quarry is a boss.", impact = "Higher values slow boons on bosses.")
    long bossPaceMultiplier = 2L;
    @ConfigDoc(value = "How long each free boon lasts, in ticks.", impact = "Higher values keep the boons up longer.")
    int boonTicks = 100;
    @ConfigDoc(value = "How long each outline refresh lasts, in ticks.", impact = "Higher values keep the outline after you move out of range.")
    int glowRefreshTicks = 10;
  }
}
