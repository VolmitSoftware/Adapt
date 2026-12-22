package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.AxeThrowingAxe;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Golemancy leading Axes, third ability: a thrown axe that hits a mob or lands near one of your golems is caught by the
 * nearest golem and thrown on to the next hostile it can see, up to a few golems a throw, before it flies home with the
 * throw cooldown reset.
 */
public final class RelayThrow extends PairAbility<RelayThrow.Config> {
  private final Id key = Id.adapt("golemancy/relay_throw");
  private final Map<UUID, Chain> chains = playerState();

  public RelayThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    requires(AxeThrowingAxe.ID);
    AxeThrow.onImpact(key, this::impact);
  }

  @Override
  public void unregister() {
    AxeThrow.onImpact(key, null);
    chains.clear();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().relaysByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().catchRadius, 0), 2);
    statLore(v, Format.f(getConfig().relayRange, 0), 3);
  }

  /** A thrown axe struck {@code hit} or a block at {@code at}: the nearest golem catches it and throws it on. */
  private @Nullable AxeThrow.Relay impact(PlayerRef owner, EntityRef axe, ItemRef item, Loc at, @Nullable LivingRef hit) {
    if (getActiveLevel(owner) <= 0 || !requirementsMet(owner)) {
      chains.remove(owner.uuid());
      return null;
    }
    long now = System.currentTimeMillis();
    Chain chain = chains.get(owner.uuid());
    if (chain == null || now > chain.deadline) {
      chain = new Chain(item.type());
      chains.put(owner.uuid(), chain);
    }
    if (hit != null) {
      chain.struck.add(hit.uuid());
      golemBlow(owner, chain, hit);
    }
    chain.pending = null;
    Hop hop = new Hop(chain, at);
    boolean farmed = hit != null && Mutations.farmed(owner, hit);
    if (!fire(owner, hit, at, farmed, hop) || hop.relay == null) {
      chains.remove(owner.uuid());
      if (!chain.golems.isEmpty()) {
        flyHome(owner, chain.axe);
      }
      return null;
    }
    chain.deadline = now + (hop.relay.flightTicks() * 50L) + getConfig().graceMillis;
    return hop.relay;
  }

  /** The golem that threw the axe at {@code hit} adds its own attack to the axe's. */
  private void golemBlow(PlayerRef owner, Chain chain, LivingRef hit) {
    MobRef golem = chain.pending == null || !chain.pending.equals(hit.uuid()) ? null : chain.thrower;
    if (golem == null || hit instanceof PlayerRef || !TargetRules.harmable(this, owner, hit)) {
      return;
    }
    double attack = golem.hasAttribute(Attributes.ATTACK_DAMAGE) ? golem.attributeValue(Attributes.ATTACK_DAMAGE) : getConfig().unarmedAttack;
    AdaptApi.scheduler().runEntity(hit, () -> hit.damage(attack, golem));
    AxesKit.addSunder(owner, hit, getConfig().sunderStacks);
  }

  @Override
  public Outcome run(BlockUse use) {
    Hop hop = context(Hop.class);
    PlayerRef owner = use.player();
    if (hop == null || hop.chain.golems.size() >= byLevel(getConfig().relaysByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Loc at = hop.at;
    GolemHandle golem = Golems.nearest(Golems.near(owner.uuid(), at, getConfig().catchRadius,
        (GolemHandle h) -> !hop.chain.golems.contains(h.id())), at);
    if (golem == null) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    Loc hand = body.location().add(0D, body.height() * 0.7D, 0D);
    LivingRef next = target(owner, body, hand, hop.chain);
    if (next == null) {
      return Outcome.MISSED;
    }
    Vec3 aim = next.location().position().add(0D, next.height() * 0.5D, 0D).subtract(hand.position());
    double distance = aim.length();
    int flight = (int) Math.ceil(distance / getConfig().relaySpeed) + getConfig().flightMargin;
    hop.relay = new AxeThrow.Relay(hand, aim.normalize().multiply(getConfig().relaySpeed), flight);
    hop.chain.golems.add(golem.id());
    hop.chain.pending = next.uuid();
    hop.chain.thrower = body;
    cue(body.location(), new FxCue(GolemancyDeclarations.CUE_RELAY_THROW, FxArgs.builder().vector("to", aim.add(0D, body.height() * 0.7D, 0D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .line(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("oak_log"))), aim.x(), aim.y() + body.height() * 0.7D,
                aim.z(), (int) Math.max(4D, distance * 2D))
            .sound(Sounds.ITEM_TRIDENT_RETURN, 0.4F, 0.7F));
    return Outcome.QUIET;
  }

  /** The nearest hostile mob the golem can see within range that this throw has not struck. */
  private @Nullable LivingRef target(PlayerRef owner, MobRef golem, Loc hand, Chain chain) {
    double range = getConfig().relayRange;
    WorldRef world = golem.world();
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef near : golem.nearbyEntities(range, range, range)) {
      if (!(near instanceof LivingRef mob) || near instanceof PlayerRef || mob.isDead() || chain.struck.contains(mob.uuid())
          || !(mob.has(EntityTrait.MONSTER) || mob.has(EntityTrait.ENEMY)) || mob.tameOwner() != null || Golems.of(mob).isPresent()
          || TargetRules.claimed(mob) || !TargetRules.harmable(this, owner, mob)) {
        continue;
      }
      Vec3 line = mob.location().position().add(0D, mob.height() * 0.5D, 0D).subtract(hand.position());
      double distance = line.length();
      if (distance > range || distance >= bestDistance || (distance > 1.0E-3D && world.rayTraceBlock(hand.position(), line.normalize(), distance, false) != null)) {
        continue;
      }
      best = mob;
      bestDistance = distance;
    }
    return best;
  }

  /** The relayed axe is on its way home: its throw cooldown resets and it lands in the hand with a pickup pop. */
  private void flyHome(PlayerRef owner, Id axe) {
    AxeThrow.scaleCooldown(owner, axe, 0D);
    AdaptApi.scheduler().runEntity(owner, () -> cue(owner.location(),
        new FxCue(GolemancyDeclarations.CUE_RELAY_THROW, FxArgs.builder().flag("home", true).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.3F, 1.1F)),
        getConfig().homeTicks);
  }

  /** One throw's relays so far. */
  private static final class Chain {
    final Id axe;
    final Set<UUID> struck = new HashSet<>();
    final Set<UUID> golems = new HashSet<>();
    @Nullable UUID pending;
    @Nullable MobRef thrower;
    long deadline;

    Chain(Id axe) {
      this.axe = axe;
    }
  }

  /** One impact being turned into a relay; {@link #run} fills the relay. */
  private static final class Hop {
    final Chain chain;
    final Loc at;
    AxeThrow.@Nullable Relay relay;

    Hop(Chain chain, Loc at) {
      this.chain = chain;
      this.at = at;
    }
  }

  @ConfigDescription("A thrown axe is caught by your golems and thrown on to the next mob, then comes back to your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golem throws one axe throw relays through at levels 1, 2 and 3.", impact = "Higher values chain the axe through more mobs.")
    int[] relaysByLevel = {2, 3, 5};
    @ConfigDoc(value = "Blocks from where the axe lands or strikes within which a golem catches it.", impact = "Higher values let golems farther away catch the axe.")
    double catchRadius = 6D;
    @ConfigDoc(value = "Blocks from the catching golem the next hostile is looked for within.", impact = "Higher values relay to farther mobs.")
    double relayRange = 12D;
    @ConfigDoc(value = "Blocks per tick a relayed axe flies at.", impact = "Higher values fly the relay faster.")
    double relaySpeed = 1.6D;
    @ConfigDoc(value = "Extra ticks a relayed axe may fly beyond its straight line.", impact = "Higher values forgive a late impact.")
    int flightMargin = 6;
    @ConfigDoc(value = "Attack of a golem body with no attack of its own.", impact = "Higher values hit harder with such bodies.")
    double unarmedAttack = 4D;
    @ConfigDoc(value = "Sunder stacks each relay hit adds when you hold Sundering Cleave.", impact = "Higher values strip more armor per relay.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Ticks after the last relay before the axe lands in your hand and the pickup cue plays.", impact = "Higher values delay the cue.")
    int homeTicks = 12;
    @ConfigDoc(value = "Milliseconds past a relay's flight before its throw counts as a new one.", impact = "Higher values keep a slow chain together.")
    long graceMillis = 2_000L;
  }
}
