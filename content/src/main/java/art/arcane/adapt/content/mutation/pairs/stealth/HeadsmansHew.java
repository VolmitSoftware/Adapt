package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.Unaware;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Axes, third ability: an axe hit on a creature that is not after you, which Death Mark judged and did
 * not kill, takes a share of its max health as armor-ignoring damage and full Sunder stacks.
 */
public final class HeadsmansHew extends PairAbility<HeadsmansHew.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final int HARD_MAX_REMEMBERED = 4_096;
  private final Map<UUID, Long> hewn = new ConcurrentHashMap<>();
  private Subscription outcomeHook = Subscription.NONE;

  public HeadsmansHew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    requires(DeathMark.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxExtra, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bossShareByLevel, level), 1), 3);
    statLore(v, Format.duration(getConfig().perMobMillis, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    outcomeHook = DeathMark.onOutcome(this::judged);
  }

  @Override
  public void unregister() {
    outcomeHook.cancel();
    hewn.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Death Mark judged an unseen or opening hit: the ones it did not kill are ours. */
  private void judged(PlayerRef player, LivingRef target, DeathMark.Outcome outcome, EntityDamageByEntityEvent hit) {
    if (outcome != DeathMark.Outcome.EXECUTED && eligible(player, target, hit)) {
      fire(player, target, target.location(), false, hit);
    }
  }

  /** Death Mark never judges a boss, so an axe hit on one is read here. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (e.isCancelled() || combat == null || !TargetRules.isBoss(combat.target())
        || !eligible(combat.attacker(), combat.target(), e)) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
  }

  private boolean eligible(PlayerRef player, LivingRef target, EntityDamageByEntityEvent hit) {
    return getActiveLevel(player) > 0 && target instanceof MobRef && hit.damager() instanceof PlayerRef striker
        && striker.uuid().equals(player.uuid()) && ItemKinds.isAxe(player.inventory().mainHand())
        && !TargetRules.claimed(target) && TargetRules.harmable(this, player, target) && !huntingYou(player, target)
        && Unaware.of(player, target) && due(target);
  }

  private static boolean huntingYou(PlayerRef player, LivingRef target) {
    LivingRef hunted = ((MobRef) target).target();
    return hunted != null && hunted.uuid().equals(player.uuid());
  }

  private boolean due(LivingRef target) {
    Long until = hewn.get(target.uuid());
    return until == null || until <= AdaptApi.clock().millis();
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (hit == null || !(hit.entity() instanceof LivingRef target) || !due(target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    boolean boss = TargetRules.isBoss(target);
    double share = boss ? byLevel(c.bossShareByLevel, use.level()) : byLevel(c.shareByLevel, use.level());
    double extra = Math.min(boss ? c.bossMaxExtra : c.maxExtra, StealthExecution.maxHealth(target) * share);
    remember(target);
    WoodsmansSwitch.shred(player, target);
    AbilityDamage.dealAs(target, extra, MAGIC, player);
    Loc at = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(StealthDeclarations.cue("headsmans_hew"), FxArgs.builder()
            .vector("from", player.location().position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.DAMAGE_INDICATOR, 4, 0.2D, 0.2D, 0.2D, 0.1D, 0.1D)
            .particle(Particles.CRIT, 6, 0.2D, 0.2D, 0.2D, 0.3D, 0.2D)
            .chord(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.6F, Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.7F, 0.7F,
                Sounds.BLOCK_ANVIL_LAND, 0.2F, 1.5F));
    addStat(player, "stealth.headsmans-hew.hews", 1);
    return Outcome.QUIET;
  }

  private void remember(LivingRef target) {
    long now = AdaptApi.clock().millis();
    if (hewn.size() >= HARD_MAX_REMEMBERED) {
      hewn.values().removeIf((Long until) -> until <= now);
    }
    hewn.put(target.uuid(), now + getConfig().perMobMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    hewn.remove(e.entity().uuid());
  }

  @ConfigDescription("An axe hit on a creature that is not after you, which Death Mark does not kill, takes a share of its max health and full Sunder stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the creature's max health dealt as extra damage at levels 1, 2 and 3.", impact = "Higher values take bigger bites out of tough creatures.")
    double[] shareByLevel = {0.35D, 0.45D, 0.6D};
    @ConfigDoc(value = "Most extra damage one hit deals to an ordinary creature.", impact = "Higher values let huge creatures lose more.")
    double maxExtra = 60D;
    @ConfigDoc(value = "Share of a boss's max health dealt as extra damage at levels 1, 2 and 3.", impact = "Higher values hurt bosses more.")
    double[] bossShareByLevel = {0.05D, 0.075D, 0.1D};
    @ConfigDoc(value = "Most extra damage one hit deals to a boss.", impact = "Higher values let bosses lose more.")
    double bossMaxExtra = 30D;
    @ConfigDoc(value = "How long before the same creature can be hewn again, in milliseconds.", impact = "Higher values allow one big bite per creature less often.")
    long perMobMillis = 20_000L;
  }
}
