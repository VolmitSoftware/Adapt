package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Axes, third ability: a thrown axe hits like a thrown trident. It takes Maelstrom's trident damage
 * bonus, counts toward Storm Strike and strikes mobs wet or dry, and spends the Sunder stacks Breaching Trident laid.
 */
public final class StormHatchet extends PairAbility<StormHatchet.Config> {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

  /** One thrown-axe hit: the creature it damaged and the axe that flew. */
  private record Hit(LivingRef target, Id axe) {
  }

  private final Map<UUID, Id> axeTypes = new ConcurrentHashMap<>();
  private final Set<UUID> striking = ConcurrentHashMap.newKeySet();
  private Subscription hits = Subscription.NONE;
  private Subscription throwsSeen = Subscription.NONE;
  private Subscription dryStrikes = Subscription.NONE;

  public StormHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
    requires(Worldsplitter.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    throwsSeen = Worldsplitter.onThrown(getId(), (PlayerRef player, UUID axe, Vec3 direction, int slot) -> {
      AxesKit.Launched launched = AxesKit.justThrown(player);
      axeTypes.put(player.uuid(), launched == null ? player.inventory().mainHand().type() : launched.axeType());
    });
    hits = Worldsplitter.onHit((PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) -> {
      if (phase == Worldsplitter.Phase.OUTBOUND && getActiveLevel(owner) > 0 && canDamageTarget(owner, target)) {
        fire(owner, target, target.location(), false, new Hit(target, axeTypes.getOrDefault(owner.uuid(), IRON_AXE)));
      }
    });
    dryStrikes = SeaborneStormStrike.wetOverride(getId(),
        (PlayerRef attacker, LivingRef target) -> !(target instanceof PlayerRef) && striking.contains(attacker.uuid()));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perStackByLevel, level), 1), 1);
    statLore(v, level >= getConfig().arcLevel ? getConfig().arcTargets : 0, 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = hit.target();
    int level = use.level();
    if (!target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    boolean farmed = Mutations.farmed(player, target);
    double bonus = Maelstrom.tridentBonus(player);
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    double base = splitter == null ? 0D : AxeThrow.meleeBaseDamage(hit.axe()) * splitter.getDamageMultiplier(splitter.getActiveLevel(player));
    if (bonus > 0D && base > 0D) {
      AbilityDamage.deal(target, base * bonus, player);
    }
    if (!farmed) {
      strike(player, target);
    }
    BreachingTrident.Spent spent = BreachingTrident.spend(player, target);
    if (spent.stacks() > 0) {
      AbilityDamage.deal(target, spent.stacks() * byLevel(getConfig().perStackByLevel, level), player);
    }
    List<LivingRef> arcs = level >= getConfig().arcLevel && spent.stacks() >= getConfig().arcStacks ? arc(player, target) : List.of();
    show(player, target, spent.stacks(), arcs);
    return Outcome.QUIET;
  }

  /** Storm Strike's bolt on the target, wet or dry for a mob. */
  private void strike(PlayerRef player, LivingRef target) {
    SeaborneStormStrike storm = SeaborneKit.storm();
    if (storm == null) {
      return;
    }
    striking.add(player.uuid());
    try {
      storm.strikeAt(player, target);
    } finally {
      striking.remove(player.uuid());
    }
  }

  /** Calls a bolt on up to {@link Config#arcTargets} other hostile creatures near the target; arcs never arc again. */
  private List<LivingRef> arc(PlayerRef player, LivingRef target) {
    double damage = SeaborneKit.stormDamage(player);
    List<LivingRef> struck = new ArrayList<>();
    for (LivingRef other : SeaborneKit.around(player, target.location(), getConfig().arcRadius)) {
      if (struck.size() >= getConfig().arcTargets) {
        break;
      }
      if (other.uuid().equals(target.uuid()) || other instanceof PlayerRef || !other.has(EntityTrait.ENEMY)
          || !canDamageTarget(player, other)) {
        continue;
      }
      if (SeaborneKit.bolt(player, other, damage)) {
        struck.add(other);
      }
    }
    return struck;
  }

  private void show(PlayerRef player, LivingRef target, int stacks, List<LivingRef> arcs) {
    FxArgs.Builder args = FxArgs.builder().integer("stacks", stacks);
    for (int i = 0; i < arcs.size(); i++) {
      args.vector("arc" + i, arcs.get(i).location().add(0D, arcs.get(i).height() * 0.5D, 0D).position());
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.STORM_HATCHET, args.build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ELECTRIC_SPARK, 10, 0D, 0D, 0D, 0.4D, 0.1D)
            .sound(Sounds.ENTITY_LIGHTNING_BOLT_IMPACT, 0.5F, 1.6F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    axeTypes.remove(e.player().uuid());
    striking.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    hits.cancel();
    throwsSeen.cancel();
    dryStrikes.cancel();
    axeTypes.clear();
    striking.clear();
    super.unregister();
  }

  @ConfigDescription("Thrown axes hit like your trident: Maelstrom's damage bonus, Storm Strike lightning and the Sunder stacks your trident laid.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage each Sunder stack adds to a thrown axe hit at levels 1, 2 and 3.", impact = "Higher values make the axe follow a trident throw harder.")
    double[] perStackByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Level from which a hit that spends enough stacks forks a bolt to nearby hostiles.", impact = "Lower values unlock the fork sooner.")
    int arcLevel = 3;
    @ConfigDoc(value = "Sunder stacks a hit must spend to fork a bolt.", impact = "Higher values ask for more trident throws first.")
    int arcStacks = 3;
    @ConfigDoc(value = "Most extra hostile creatures a fork strikes.", impact = "Higher values spread the bolt to more mobs.")
    int arcTargets = 2;
    @ConfigDoc(value = "Radius around the struck creature a fork reaches, in blocks.", impact = "Higher values fork to mobs farther away.")
    double arcRadius = 4D;
  }
}
