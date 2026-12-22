package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Discovery, first ability: parry a creature whose Field Notes you have banked and for a few seconds
 * your hits on it ignore part of its armor and land harder. A player attacker gives only a small bonus.
 */
public final class WeakPoint extends ShieldAbility<WeakPoint.Config> {
  private static final GlowLayer GLOW = new GlowLayer(Id.adapt("glow/blocking_weak_point"), 620);
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");

  private final Map<UUID, Map<UUID, Window>> windows = playerState();

  public WeakPoint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("target"), Hook.PARRY);
  }

  @Override
  public void unregister() {
    windows.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.pc(byLevel(c.armorIgnoreByLevel, level), 0), 1);
    statLore(v, "+" + Format.pc(byLevel(c.bonusByLevel, level), 0), 2);
    statLore(v, "+" + Format.pc(byLevel(c.playerBonusByLevel, level), 0), 3);
    statLore(v, Format.duration(c.windowMillis, 0), 4);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !attacker.uuid().equals(defender.uuid())
        && (attacker instanceof PlayerRef || DiscoveryFieldNotes.studied(defender, attacker.type()))) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    boolean player = target instanceof PlayerRef;
    double share = player ? 1D : studyShare(p, target, c.belowCapShare);
    if (share <= 0D) {
      return Outcome.MISSED;
    }
    double bonus = player ? byLevel(c.playerBonusByLevel, level) : byLevel(c.bonusByLevel, level) * share;
    double pierce = player || TargetRules.isBoss(target) ? 0D : byLevel(c.armorIgnoreByLevel, level) * share;
    long now = AdaptApi.clock().millis();
    Map<UUID, Window> held = windows.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    held.values().removeIf((Window open) -> open.until() <= now);
    held.put(target.uuid(), new Window(now + c.windowMillis, bonus, pierce));
    mark(p, target, (int) (c.windowMillis / 50L));
    return Outcome.QUIET;
  }

  /**
   * Raises an open window's hits on its creature and lets part of them through its armor. Runs after the HIGH damage
   * adders, Field Notes among them, so the pierce covers the whole hit.
   */
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void strike(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim)) {
      return;
    }
    PlayerRef p = SpeciesNotes.attacker(e.damager());
    Map<UUID, Window> held = p == null ? null : windows.get(p.uuid());
    Window open = held == null ? null : held.get(victim.uuid());
    if (open == null) {
      return;
    }
    if (open.until() <= AdaptApi.clock().millis()) {
      held.remove(victim.uuid(), open);
      return;
    }
    if (getActiveLevel(p) <= 0 || !canDamageTarget(p, victim)) {
      return;
    }
    e.setDamage(e.damage() * (1D + open.bonus()));
    CombatMath.pierce(e, open.pierce());
  }

  /**
   * How much of the full payoff the player's Field Notes give against the creature's species: 1 at the cap of their
   * Field Notes level, {@code belowCap} with any notes under it, 0 when unstudied. Players are never a species.
   */
  static double studyShare(PlayerRef p, LivingRef creature, double belowCap) {
    if (creature instanceof PlayerRef || !DiscoveryFieldNotes.studied(p, creature.type())) {
      return 0D;
    }
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    return notes != null && notes.capped(p, creature.type()) ? 1D : belowCap;
  }

  /** The amber crosshair on the creature and its glow, seen by the owner alone. */
  private void mark(PlayerRef p, LivingRef target, int ticks) {
    ViewerGlowPort.current().setFor(GLOW, target, p, SkillMaterial.DISCOVERY_BRASS, ticks);
    FxArgs args = FxArgs.builder().entity("target", target.uuid()).number("height", target.height())
        .integer("ticks", ticks).build();
    FxAttach drawn = Fx.attachOwn(this, p, new FxCue(BlockingDeclarations.CUE_WEAK_POINT, args), FxKind.AESTHETIC);
    if (drawn.active()) {
      AdaptApi.scheduler().runEntity(p, drawn::end, ticks, drawn::end);
      return;
    }
    Loc at = FxAnchors.contact(target, p.location());
    Fx.now(this, at, FxPriority.COMBAT, FxKind.AESTHETIC, p).only(p)
        .particle(Particles.ENCHANT, 8, 0D, 0D, 0D, 0.25D, 0.4D)
        .sound(CHIME, 0.7F, 1.1F);
  }

  /** An open window: when it ends, the damage bonus and the share of each hit that ignores armor. */
  record Window(long until, double bonus, double pierce) {
  }

  @ConfigDescription("Parry a species you have studied and your hits on it ignore armor and land harder for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the opening lasts after a parry, in milliseconds.", impact = "Higher values give more hits in each opening.")
    long windowMillis = 4000L;
    @ConfigDoc(value = "Share of each hit that ignores the creature's armor at Field Notes cap, at levels 1, 2 and 3; bosses never lose armor.", impact = "Higher values cut through armored creatures.")
    double[] armorIgnoreByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage bonus on the creature at Field Notes cap, at levels 1, 2 and 3.", impact = "Higher values make each opening hit harder.")
    double[] bonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Damage bonus on a parried player at levels 1, 2 and 3; players never lose armor.", impact = "Higher values make the ability stronger in PvP.")
    double[] playerBonusByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Share of the payoff a species gives while its Field Notes are below the cap.", impact = "Higher values reward partial study more.")
    double belowCapShare = 0.5D;
  }
}
