package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Axes, third ability: every creature a Sundering Cleave swing or a Worldsplitter return strikes is
 * coated in honey, slowed, unable to jump and unmoved by knockback; a coated hostile mob carrying enough shred stacks
 * is stuck fast once per coat. Players and bosses are only slowed.
 */
public final class HoneyedEdge extends PairAbility<HoneyedEdge.Config> {
  static final String CUE = "honeyed_edge";
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id COAT = Id.adapt("herbalism/honeyed_edge");
  private static final ParticleSpec DRIPPING_HONEY = ParticleSpec.of(Id.minecraft("dripping_honey"));
  private static final ParticleSpec FALLING_HONEY = ParticleSpec.of(Id.minecraft("falling_honey"));
  private static final Id HONEY_STEP = Id.minecraft("block.honey_block.step");

  private final Map<UUID, Coat> coats = new ConcurrentHashMap<>();
  private Subscription cleaveHook = Subscription.NONE;
  private Subscription returnHook = Subscription.NONE;

  public HoneyedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().coatTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().stuckTicksByLevel, level) * 50L, 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    cleaveHook = SunderingCleave.onCleave((PlayerRef player, SunderingCleave.Cleave cleave) -> {
      List<LivingRef> struck = new ArrayList<>();
      struck.add(cleave.primary());
      struck.addAll(cleave.arcTargets());
      struck(player, struck);
    });
    returnHook = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void returned(PlayerRef owner, List<LivingRef> passed) {
        struck(owner, passed);
      }
    });
  }

  @Override
  public void unregister() {
    cleaveHook.cancel();
    returnHook.cancel();
    for (Map.Entry<UUID, Coat> entry : List.copyOf(coats.entrySet())) {
      end(entry.getKey(), entry.getValue());
    }
    super.unregister();
  }

  /** One swing or return pass struck {@code struck}. */
  void struck(PlayerRef player, List<LivingRef> struck) {
    if (!struck.isEmpty() && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, new Strike(List.copyOf(struck)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Set<UUID> seen = new HashSet<>();
    int coated = 0;
    for (LivingRef target : strike.struck()) {
      if (!seen.add(target.uuid()) || !target.isValid() || target.isDead() || target.uuid().equals(player.uuid())
          || (!(target instanceof PlayerRef) && TargetRules.claimed(target)) || !TargetRules.harmable(this, player, target)) {
        continue;
      }
      if (coat(player, target, use.level())) {
        coated++;
      }
    }
    if (coated == 0) {
      return Outcome.MISSED;
    }
    addStat(player, "herbalism.honeyed-edge.coated", coated);
    return Outcome.QUIET;
  }

  /** Coats {@code target} unless its coat was laid too recently, then checks it for a hold; false when nothing changed. */
  private boolean coat(PlayerRef player, LivingRef target, int level) {
    long now = AdaptApi.clock().tick();
    Coat held = coats.get(target.uuid());
    boolean refresh = held == null || now >= held.until || now - held.laid >= refreshTicks();
    if (refresh) {
      held = lay(target, level, now);
    }
    if (!(target instanceof PlayerRef) && !boss(target) && target.has(EntityTrait.ENEMY) && !held.stuckUsed) {
      Coat coat = held;
      AdaptApi.scheduler().runEntity(target, () -> stick(player, target, coat, level), 1L);
    }
    return refresh;
  }

  private Coat lay(LivingRef target, int level, long now) {
    int ticks;
    if (target instanceof PlayerRef) {
      ticks = getConfig().playerCoatTicks;
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
    } else if (boss(target)) {
      ticks = byLevel(getConfig().coatTicksByLevel, level);
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
    } else {
      ticks = byLevel(getConfig().coatTicksByLevel, level);
      target.setTransientModifier(Attributes.KNOCKBACK_RESISTANCE,
          new AttributeMod(COAT, getConfig().knockbackResistance, AttributeOperation.ADD_VALUE));
      boolean grounded = target.hasAttribute(Attributes.JUMP_STRENGTH)
          && target.setTransientModifier(Attributes.JUMP_STRENGTH, new AttributeMod(COAT, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL));
      int amplifier = grounded ? getConfig().slownessAmplifier : getConfig().slownessAmplifier + 1;
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier));
    }
    Coat coat = new Coat(now, now + ticks);
    Coat replaced = coats.put(target.uuid(), coat);
    if (replaced != null) {
      replaced.superseded = true;
    }
    AdaptApi.scheduler().runEntity(target, () -> end(target.uuid(), coat), ticks);
    coat.target = target;
    cue(target, ticks, false);
    return coat;
  }

  /** The hold: a coated hostile mob with enough shred stacks stops dead, once per coat. */
  private void stick(PlayerRef player, LivingRef target, Coat coat, int level) {
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave == null || coat.stuckUsed || coat.superseded || coats.get(target.uuid()) != coat || !target.isValid()
        || target.isDead() || cleave.stacks(player, target) < getConfig().stuckShred) {
      return;
    }
    int ticks = byLevel(getConfig().stuckTicksByLevel, level);
    if (Roots.apply(this, target, ticks, player, 0D)) {
      coat.stuckUsed = true;
      addStat(player, "herbalism.honeyed-edge.stuck", 1);
      cue(target, ticks, true);
    }
  }

  private void end(UUID id, Coat coat) {
    if (!coats.remove(id, coat)) {
      return;
    }
    LivingRef target = coat.target;
    if (target != null && target.isValid()) {
      target.removeModifier(Attributes.KNOCKBACK_RESISTANCE, COAT);
      target.removeModifier(Attributes.JUMP_STRENGTH, COAT);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    coats.remove(e.entity().uuid());
  }

  private boolean boss(LivingRef target) {
    return target.has(EntityTrait.BOSS) || getConfig().bossTypes.contains(target.type().toString());
  }

  private long refreshTicks() {
    return (getConfig().refreshMillis + 49L) / 50L;
  }

  /** Honey runs down the creature for the coat; a hold sets a pool of amber glue at its feet instead. */
  private void cue(LivingRef target, int ticks, boolean stuck) {
    FxArgs args = FxArgs.builder().integer("ticks", ticks).flag("stuck", stuck).number("height", target.height())
        .number("width", target.width()).build();
    HerbalismFidelity.cue(this, target, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, null, (FxEmitter fx) -> {
      if (stuck) {
        fx.ring(DRIPPING_HONEY, Math.max(0.3D, target.width() * 0.6D), 6, 0.1D).sound(HONEY_STEP, 0.8F, 0.8F);
      } else {
        fx.particle(DRIPPING_HONEY, 6, 0D, target.height() * 0.7D, 0D, Math.max(0.2D, target.width() * 0.4D), 0D)
            .particle(FALLING_HONEY, 3, 0D, target.height() * 0.4D, 0D, 0.2D, 0D)
            .sound(Sounds.BLOCK_HONEY_BLOCK_SLIDE, 0.7F, 1.0F);
      }
    });
  }

  private record Strike(List<LivingRef> struck) {
  }

  private static final class Coat {
    private final long laid;
    private final long until;
    private volatile boolean stuckUsed;
    private volatile boolean superseded;
    private volatile LivingRef target;

    private Coat(long laid, long until) {
      this.laid = laid;
      this.until = until;
    }
  }

  @ConfigDescription("Sundering Cleave coats what it hits in honey: slowed, unable to jump and unmoved by knockback, and stuck fast once heavily shredded.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a coat lasts on a creature at levels 1, 2 and 3.", impact = "Higher values keep the pack in the arc longer.")
    int[] coatTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Ticks a heavily shredded hostile mob is stuck fast at levels 1, 2 and 3.", impact = "Higher values give longer hard holds.")
    int[] stuckTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Shred stacks a coated hostile mob needs to be stuck fast.", impact = "Lower values make holds easier to reach.")
    int stuckShred = 3;
    @ConfigDoc(value = "Least time between two coats on one creature, in milliseconds.", impact = "Lower values renew the coat and its hold more often.")
    long refreshMillis = 2_000L;
    @ConfigDoc(value = "Slowness amplifier on a coated creature that is not a player or a boss (1 is Slowness II); one higher where the game has no jump strength attribute.", impact = "Higher values slow coated mobs more.")
    int slownessAmplifier = 1;
    @ConfigDoc(value = "Knockback resistance a coat adds to a creature that is not a player or a boss.", impact = "Higher values keep coated mobs from being knocked out of the arc.")
    double knockbackResistance = 1D;
    @ConfigDoc(value = "Ticks of Slowness I a coated player gets; players can still jump and are never stuck.", impact = "Higher values slow players longer.")
    int playerCoatTicks = 30;
    @ConfigDoc(value = "Creature types that get Slowness I only, as namespaced ids.", impact = "Add a modded boss to keep it from being held.")
    List<String> bossTypes = new ArrayList<>(List.of("minecraft:wither", "minecraft:ender_dragon", "minecraft:warden",
        "minecraft:elder_guardian"));
  }
}
