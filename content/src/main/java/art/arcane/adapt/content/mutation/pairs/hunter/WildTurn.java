package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Axes, third ability: a hit that sets off Blood Frenzy with an axe in hand arms a full turn, and the
 * next axe swing inside the window strikes everything round the player and shreds it to Sundering Cleave's cap.
 */
public final class WildTurn extends PairAbility<WildTurn.Config> {
  private static final Id RAVAGER_ATTACK = Id.minecraft("entity.ravager.attack");
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  /** Half arc of a full turn, in degrees. */
  private static final double FULL_TURN = 180D;

  /** When each armed player's turn lapses, in wall-clock millis. */
  private final Map<UUID, Long> armed = new ConcurrentHashMap<>();
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private Subscription frenzyHook = Subscription.NONE;

  public WildTurn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(SunderingCleave.ID, BloodFrenzy.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    frenzyHook = BloodFrenzy.onFrenzy(this::frenzied);
  }

  @Override
  public void unregister() {
    frenzyHook.cancel();
    armed.clear();
    super.unregister();
  }

  /** Whether the player's next axe swing is a turn. */
  boolean armed(PlayerRef player) {
    Long until = armed.get(player.uuid());
    return until != null && until > AdaptApi.clock().millis();
  }

  void frenzied(BloodFrenzy.Grant grant) {
    PlayerRef player = grant.player();
    if (grant.cause() != BloodFrenzy.Cause.STRUCK || getActiveLevel(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || !readyToFire(player)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    armed.put(player.uuid(), now + getConfig().windowMillis);
    HudStatus.duration(player.uuid(), this, now, getConfig().windowMillis);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || armed.isEmpty() || !armed(player)) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, (ItemRef item) -> AxesKit.countsAsAxe(player, item));
    if (combat == null) {
      return;
    }
    armed.remove(player.uuid());
    fire(player, combat.target(), null, false, e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    armed.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    PlayerRef player = use.player();
    if (hit == null || !(use.target() instanceof LivingRef primary) || cleave == null) {
      return Outcome.MISSED;
    }
    int cleaveLevel = cleave.getActiveLevel(player);
    if (cleaveLevel <= 0) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Config config = getConfig();
    int full = cleave.getMaxStacks(cleaveLevel);
    double radius = byLevel(config.radiusByLevel, level);
    double share = hit.damage() * byLevel(config.shareByLevel, level);
    cleave.suppressArc(player);
    if (!(primary instanceof PlayerRef)) {
      cleave.shred(player, primary, full);
    }
    List<LivingRef> round = new ArrayList<>();
    for (LivingRef target : arc.targets(player, player, radius, FULL_TURN, cleave.getMaxTargets(),
        cleave.preferenceEnabled(player, AxePreferences.PLAYERS), cleave.ignoresPassive(player))) {
      if (!target.uuid().equals(primary.uuid()) && TargetRules.harmable(this, player, target)) {
        round.add(target);
      }
    }
    long now = System.currentTimeMillis();
    for (LivingRef target : round) {
      boolean rival = target instanceof PlayerRef;
      arc.strike(target, player, rival ? share * config.playerShare : share, now,
          (LivingRef struck) -> cleave.shred(player, struck, rival ? 1 : full));
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc feet = player.location();
    cue(feet, new FxCue(HunterPairCues.WILD_TURN, FxArgs.builder().number("radius", radius)
            .integer("hits", round.size() + 1).vector("direction", feet.direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .ring(Particles.SWEEP_ATTACK, radius * 0.6D, 8, 1D)
            .ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), radius * 0.5D, 6, 1D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.9F, 0.6F, RAVAGER_ATTACK, 0.3F, 1.1F));
    addStat(player, "hunter.wild-turn.struck", round.size() + 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("After a hit sets off Blood Frenzy, your next axe swing spins all the way round and shreds everything it hits to full.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Millis after the frenzy that the next axe swing still turns.", impact = "Higher values give more time to answer the hit.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Blocks round you the turn reaches at levels 1, 2 and 3.", impact = "Higher values catch mobs further out.")
    double[] radiusByLevel = {4D, 4.5D, 5D};
    @ConfigDoc(value = "Share of the swing's damage every creature round you takes at levels 1, 2 and 3. 1.0 is the full swing.", impact = "Higher values make the turn hit harder.")
    double[] shareByLevel = {0.9D, 1.0D, 1.1D};
    @ConfigDoc(value = "Share of that damage a player round you takes; players also get one shred stack, not the full shred.", impact = "Higher values make the turn stronger in PvP.")
    double playerShare = 0.75D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
