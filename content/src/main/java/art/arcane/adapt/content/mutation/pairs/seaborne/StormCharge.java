package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.discovery.PairGolems;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Golemancy, first ability: the hits your bound golems land on hostile mobs call Storm Strike's bolt on
 * the mob, wet or dry, on a cadence per golem and inside a per-owner budget. A golem that calls a bolt is charged: it hits
 * harder and moves faster for a while.
 */
public final class StormCharge extends PairAbility<StormCharge.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final long WINDOW_MILLIS = 1_000L;

  private final Map<UUID, Owner> owners = playerState();

  public StormCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().everyByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().buffTicksByLevel, level) * 50L, 0), 3);
    statLore(v, Format.pc(getConfig().attackBonus, 0), 4);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    GolemHandle golem = PairGolems.of(e.damager());
    if (golem == null || !(e.entity() instanceof LivingRef target) || !hostileMob(target)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
    int level = owner == null || !owner.isOnline() ? 0 : getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    Owner state = owners.computeIfAbsent(owner.uuid(), (UUID ignored) -> new Owner());
    long now = System.currentTimeMillis();
    Long charged = state.chargedUntil.get(golem.entityId());
    if (charged != null && charged > now) {
      e.setDamage(e.damage() * (1D + getConfig().attackBonus));
    }
    int every = golem.body() == GolemBody.COPPER ? 1 : byLevel(getConfig().everyByLevel, level);
    int hits = state.hits.merge(golem.entityId(), 1, Integer::sum);
    if (hits >= every) {
      fire(owner, target, target.location(), Mutations.farmed(owner, target), new Hit(golem, target, state));
    }
  }

  private static boolean hostileMob(LivingRef target) {
    return !(target instanceof PlayerRef) && !target.isDead() && (target.has(EntityTrait.MONSTER) || target.has(EntityTrait.ENEMY));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    MobRef body = hit == null ? null : hit.golem().entity();
    if (body == null || !body.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int level = use.level();
    if (!reserve(hit.state())) {
      return Outcome.MISSED;
    }
    double damage = SeaborneKit.stormDamage(owner) * byLevel(getConfig().shareByLevel, level);
    if (!SeaborneKit.bolt(owner, hit.target(), damage)) {
      release(hit.state());
      return Outcome.MISSED;
    }
    hit.state().hits.put(hit.golem().entityId(), 0);
    int ticks = byLevel(getConfig().buffTicksByLevel, level);
    hit.state().chargedUntil.put(hit.golem().entityId(), System.currentTimeMillis() + ticks * 50L);
    charge(body, ticks);
    arc(owner, body, hit.target(), hit.golem().body() == GolemBody.COPPER);
    addStat(owner, "seaborne.storm_charge.bolts", 1);
    return Outcome.QUIET;
  }

  /** Takes one bolt from the owner's budget for the current second; false when the second is spent. */
  private boolean reserve(Owner state) {
    long now = System.currentTimeMillis();
    synchronized (state) {
      if (now - state.windowStart >= WINDOW_MILLIS) {
        state.windowStart = now;
        state.bolts = 0;
      }
      if (state.bolts >= getConfig().maxBoltsPerSecond) {
        return false;
      }
      state.bolts++;
      return true;
    }
  }

  private static void release(Owner state) {
    synchronized (state) {
      state.bolts = Math.max(0, state.bolts - 1);
    }
  }

  private void charge(MobRef body, int ticks) {
    SeaborneKit.layer(body, SeaborneDeclarations.Layers.CHARGED, 0, ticks);
    AdaptApi.scheduler().runEntity(body, () -> body.addEffect(EffectInstance.of(SPEED, ticks, getConfig().speedAmplifier)));
  }

  /** The blue arc from the golem to the struck mob, with the golem's patina lit when it is a copper one. */
  private void arc(PlayerRef owner, MobRef body, LivingRef target, boolean copper) {
    Loc from = body.location().add(0D, body.height() * 0.65D, 0D);
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(body, new FxCue(SeaborneDeclarations.Cues.STORM_CHARGE, FxArgs.builder().vector("to", to.position())
            .number("height", body.height()).flag("copper", copper).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          ElementLooks.boltRig(this, from, to, 8, SkillMaterial.SEABORNE_WATER, FxKind.AESTHETIC, owner);
          fallback.sound(Sounds.BLOCK_COPPER_PLACE, 0.5F, 1.3F)
              .particle(Particles.ELECTRIC_SPARK, 6, 0D, body.height() * 0.65D, 0D, 0.4D, 0.05D);
          if (copper) {
            fallback.particle(Particles.dust(SkillMaterial.GOLEMANCY_RUNE, 0.8F), 6, 0D, body.height() * 0.5D, 0D, 0.5D, 0D);
          }
        });
  }

  private static final class Owner {
    private final Map<UUID, Integer> hits = new ConcurrentHashMap<>();
    private final Map<UUID, Long> chargedUntil = new ConcurrentHashMap<>();
    private long windowStart;
    private int bolts;
  }

  private record Hit(GolemHandle golem, LivingRef target, Owner state) {
  }

  @ConfigDescription("Hits your bound golems land on hostile mobs call your Storm Strike bolt on them in any weather, and each bolt charges the golem.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits a golem lands on hostile mobs for each bolt at levels 1, 2 and 3; copper golems strike on every hit.", impact = "Higher values call bolts less often.")
    int[] everyByLevel = {3, 2, 2};
    @ConfigDoc(value = "Share of your Storm Strike damage each golem bolt deals at levels 1, 2 and 3.", impact = "Higher values make golem bolts hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks a golem stays charged after calling a bolt at levels 1, 2 and 3.", impact = "Higher values keep golems hitting harder and moving faster for longer.")
    int[] buffTicksByLevel = {160, 240, 360};
    @ConfigDoc(value = "Most golem bolts per second across all golems of one owner.", impact = "Higher values let a large army call more lightning.")
    int maxBoltsPerSecond = 4;
    @ConfigDoc(value = "Extra attack damage a charged golem deals, as a share.", impact = "Higher values make charged golems hit harder.")
    double attackBonus = 0.5D;
    @ConfigDoc(value = "Speed amplifier of a charged golem; 1 is Speed II.", impact = "Higher values make charged golems faster.")
    int speedAmplifier = 1;
  }
}
