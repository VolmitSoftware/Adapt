package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Excavation, second ability: a creature Seismic Throw hurls onto natural ground is buried when it
 * lands at or under a share of its health, a kill that is yours, and is stuck in the ground for a moment otherwise.
 */
public final class SixFeetUnder extends HurlAbility<SixFeetUnder.Config> {
  static final Id CUE = UnarmedDeclarations.cue("six_feet_under");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WARDEN = Id.minecraft("warden");
  private static final int PRUNE_AT = 256;

  /** Thrown creature, then the tick its landing watch runs out; one throw is told by both the hit and the grab. */
  private final Map<UUID, Long> following = new ConcurrentHashMap<>();

  public SixFeetUnder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().thresholdByLevel, level), 0), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    following.clear();
    super.unregister();
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    Long until = following.get(target.uuid());
    if (until != null && until >= now) {
      return;
    }
    if (following.size() > PRUNE_AT) {
      following.values().removeIf((Long done) -> done < now);
    }
    following.put(target.uuid(), now + getConfig().maxFlightTicks);
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!flight.landed()) {
        return false;
      }
      following.remove(target.uuid());
      fire(player, target, target.location(), false, new Landing(target));
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    PlayerRef player = use.player();
    if (landing == null) {
      return Outcome.MISSED;
    }
    LivingRef target = landing.thrown();
    BlockRef ground = target.world().blockAt(target.location()).relative(BlockFace.DOWN);
    if (!target.isValid() || target.isDead() || !ground.isSolid() || XpProvenance.isPlayerPlaced(ground)
        || Mutations.farmed(ground) || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    boolean buried = false;
    int held = 0;
    if (target instanceof PlayerRef) {
      held = c.playerRootTicks;
      target.addEffect(EffectInstance.of(SLOWNESS, held, c.playerSlowAmplifier));
    } else if (TargetRules.isBoss(target) || WARDEN.equals(target.type())) {
      return Outcome.MISSED;
    } else if (!TargetRules.claimed(target) && target.health() <= target.maxHealth() * byLevel(c.thresholdByLevel, level)) {
      buried = true;
      AbilityDamage.deal(target, Math.max(1D, target.health() * c.overkill), player);
    } else {
      held = byLevel(c.rootTicksByLevel, level);
      if (!Roots.apply(this, target, held, player, 0D)) {
        target.addEffect(EffectInstance.of(SLOWNESS, held, c.playerSlowAmplifier));
      }
    }
    show(player, target.location(), ground, buried, held);
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, Loc at, BlockRef ground, boolean buried, int held) {
    cue(at, new FxCue(CUE, FxArgs.builder().id("block", ground.type()).flag("buried", buried).integer("ticks", held).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), buried ? 28 : 14, 0.4D, 0.1D, 0.4D, 0.12D, 0D)
            .chord(Id.minecraft("block.gravel.place"), 0.8F, 0.8F, Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.8F, 0.7F));
  }

  /** A thrown creature that landed. */
  private record Landing(LivingRef thrown) {
  }

  @ConfigDescription("A creature you throw onto natural ground is buried when it lands wounded, else stuck in the ground for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health share at or under which a landing buries the creature, at levels 1, 2 and 3.", impact = "Higher values execute healthier creatures.")
    double[] thresholdByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Ticks a healthier creature is stuck in the ground at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Ticks a thrown player is held.", impact = "Higher values hold players longer.")
    int playerRootTicks = 10;
    @ConfigDoc(value = "Slowness amplifier that holds a player, or a mob the root cannot take.", impact = "Higher values hold them more firmly.")
    int playerSlowAmplifier = 6;
    @ConfigDoc(value = "Times the creature's health the burying blow deals, so armor cannot stop it.", impact = "Lower values let armor save a buried creature.")
    double overkill = 25D;
    @ConfigDoc(value = "Longest a thrown creature is watched for its landing, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 60;
  }
}
