package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.input.Subscription;

import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Swords leading Chronos, second ability: when Second Chance rewinds you, every creature you cut with a sword during
 * the rewound seconds takes a share of that damage again.
 */
public final class EchoedWounds extends PairAbility<EchoedWounds.Config> {
  private static final Id MAGIC = Id.minecraft("magic");

  private final Map<UUID, Deque<Cut>> cuts = playerState();
  private Subscription rewindHook = Subscription.NONE;

  public EchoedWounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(SecondChance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().replayByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().capPerTarget, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    SecondChance rewind = owned(SecondChance.ID, SecondChance.class);
    if (rewind != null) {
      rewindHook = rewind.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (!landed && getActiveLevel(player) > 0) {
          fire(player, null, player.location(), false, path);
        }
      });
    }
  }

  @Override
  public void unregister() {
    rewindHook.cancel();
    super.unregister();
  }

  /** Remembers each sword hit the player lands: who took it, how much, and when. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || !(e.finalDamage() > 0D)) {
      return;
    }
    long now = System.currentTimeMillis();
    Deque<Cut> recent = cuts.computeIfAbsent(combat.attacker().uuid(), (UUID id) -> new ConcurrentLinkedDeque<>());
    recent.addLast(new Cut(combat.target(), e.finalDamage(), now));
    long oldest = now - getConfig().keepMillis;
    while (recent.size() > getConfig().maxCuts || recent.peekFirst() != null && recent.peekFirst().at() < oldest) {
      recent.pollFirst();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SecondChance.Return path = context(SecondChance.Return.class);
    PlayerRef player = use.player();
    Deque<Cut> recent = cuts.remove(player.uuid());
    if (path == null || recent == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    long from = Math.max(path.markAt(), path.castAt() - byLevel(getConfig().windowMillisByLevel, level));
    Map<UUID, Echo> echoes = new LinkedHashMap<>();
    for (Cut cut : recent) {
      if (cut.at() >= from && cut.at() <= path.castAt() && cut.target().isValid() && !cut.target().isDead()) {
        echoes.merge(cut.target().uuid(), new Echo(cut.target(), cut.damage()),
            (Echo have, Echo more) -> new Echo(have.target(), have.damage() + more.damage()));
      }
    }
    List<Echo> replayed = new ArrayList<>();
    for (Echo echo : echoes.values()) {
      double amount = amount(echo, level);
      if (amount > 0D) {
        replayed.add(new Echo(echo.target(), amount));
      }
    }
    if (replayed.isEmpty()) {
      return Outcome.MISSED;
    }
    for (Echo echo : replayed) {
      echoFx(player, echo.target());
      AdaptApi.scheduler().runEntity(echo.target(), () -> replay(player, echo.target(), echo.damage()),
          getConfig().replayDelayTicks);
    }
    return Outcome.QUIET;
  }

  private double amount(Echo echo, int level) {
    boolean players = echo.target() instanceof PlayerRef;
    double share = echo.damage() * byLevel(getConfig().replayByLevel, level) * (players ? getConfig().playerFactor : 1D);
    return Math.min(players ? getConfig().playerCap : getConfig().capPerTarget, share);
  }

  /** The replayed blow; protection is checked again when it lands, as the target may have moved into a claim. */
  private void replay(PlayerRef player, LivingRef target, double amount) {
    if (!target.isValid() || target.isDead() || !TargetRules.harmable(this, player, target)) {
      return;
    }
    if (target instanceof PlayerRef) {
      AbilityDamage.deal(target, amount, player);
    } else {
      AbilityDamage.dealAs(target, amount, MAGIC, player);
    }
  }

  private void echoFx(PlayerRef player, LivingRef target) {
    cue(target.location(), new FxCue(SwordsPairCues.ECHOED_WOUNDS, FxArgs.builder()
            .number("height", target.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), 5, 0D, target.height() * 0.5D, 0D, 0.25D, 0D)
            .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 0.6F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1F));
  }

  /** One sword hit the player landed. */
  private record Cut(LivingRef target, double damage, long at) {
  }

  /** What one target took in the rewound window, or the share of it that is replayed. */
  private record Echo(LivingRef target, double damage) {
  }

  @ConfigDescription("Rewinding with Second Chance replays the sword damage you dealt during the rewound seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back from the rewind the cuts count, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values replay more of the fight.")
    long[] windowMillisByLevel = {4_000L, 5_000L, 6_000L};
    @ConfigDoc(value = "Share of the damage dealt that is replayed at levels 1, 2 and 3.", impact = "Higher values replay more of each cut.")
    double[] replayByLevel = {0.4D, 0.7D, 1.0D};
    @ConfigDoc(value = "Most damage replayed on one creature.", impact = "Higher values let a long fight replay harder.")
    double capPerTarget = 40D;
    @ConfigDoc(value = "Multiplier applied to the replay against players.", impact = "Lower values spare players more.")
    double playerFactor = 0.5D;
    @ConfigDoc(value = "Most damage replayed on one player before armor and Resistance.", impact = "Higher values hurt players more.")
    double playerCap = 10D;
    @ConfigDoc(value = "Ticks after the rewind starts that the replay lands.", impact = "Higher values delay the replay.")
    long replayDelayTicks = 1L;
    @ConfigDoc(value = "How long a cut is remembered, in milliseconds; keep it above the longest window.", impact = "Higher values keep more cuts in memory.")
    long keepMillis = 8_000L;
    @ConfigDoc(value = "Most cuts remembered per player.", impact = "Lower values bound the bookkeeping.")
    int maxCuts = 256;
  }
}
