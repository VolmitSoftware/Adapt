package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Chronos, first ability: inside a Frozen Moment field you threw, death stops ticking for the enemy.
 * Hostile creatures there are withered, their wither, fire and sear timers stay where they were when they entered,
 * they cannot heal, and they are seared a little more each second. Players in the field only get Wither I and keep
 * healing. Leaving the field lets every timer run again.
 */
public final class WitheringHour extends PairAbility<WitheringHour.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
  private static final Id WITHER_AMBIENT = Id.minecraft("entity.wither.ambient");

  private final Map<UUID, Field> fields = new ConcurrentHashMap<>();

  public WitheringHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
    FrozenMoment.listen(getId(), (PlayerRef owner, int level, Loc center, double radius, int ticks) -> {
      if (isEnabled() && getActiveLevel(owner) > 0) {
        fire(owner, null, center, false, new Opened(center, radius, ticks));
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().witherAmplifier + 1D, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (Field field : fields.values()) {
      field.end();
    }
    fields.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Opened opened = context(Opened.class);
    PlayerRef owner = use.player();
    if (opened == null) {
      return Outcome.MISSED;
    }
    Field field = new Field(owner, opened.center(), opened.radius());
    Field previous = fields.put(owner.uuid(), field);
    if (previous != null) {
      previous.end();
    }
    long period = Math.max(1L, getConfig().checkTicks);
    field.task = AdaptApi.scheduler().repeatAt(field.center, () -> tick(field), 1L, period);
    cue(opened.center(), new FxCue(NetherDeclarations.Cues.WITHERING_HOUR, FxArgs.builder()
            .number("radius", opened.radius()).integer("ticks", opened.ticks()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(Particles.SOUL, 6, 0D, 0.8D, 0D, opened.radius() * 0.3D, 0.02D)
            .sound(CHIME, 0.5F, 0.7F).sound(WITHER_AMBIENT, 0.15F, 1.4F));
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef living) || living instanceof PlayerRef) {
      return;
    }
    for (Field field : fields.values()) {
      if (field.holds.containsKey(living.uuid()) && field.contains(living.location())) {
        e.setCancelled(true);
        return;
      }
    }
  }

  private void tick(Field field) {
    PlayerRef owner = field.owner;
    FrozenMoment moment = owned(FrozenMoment.ID, FrozenMoment.class);
    int level = getActiveLevel(owner);
    if (moment == null || level <= 0 || !owner.isOnline()
        || !moment.stasis.insideOwnBubble(owner.uuid(), field.center)) {
      fields.remove(owner.uuid(), field);
      field.end();
      return;
    }
    Config config = getConfig();
    double dps = byLevel(config.searDpsByLevel, level);
    Set<UUID> present = new HashSet<>();
    for (EntityRef nearby : field.center.world().nearbyEntities(field.center.position(), field.radius, field.radius,
        field.radius)) {
      if (!(nearby instanceof LivingRef living) || living.uuid().equals(owner.uuid()) || living.isDead()
          || !living.isValid() || living.has(EntityTrait.ARMOR_STAND) || !moment.insideOwnField(owner, living)
          || Minions.isMinion(living) || !TargetRules.harmable(this, owner, living)) {
        continue;
      }
      if (living instanceof PlayerRef) {
        living.addEffect(EffectInstance.of(WITHER, config.witherTicks, config.playerWitherAmplifier));
        continue;
      }
      present.add(living.uuid());
      hold(field, living, dps, config);
    }
    field.holds.keySet().retainAll(present);
  }

  private void hold(Field field, LivingRef living, double dps, Config config) {
    Hold held = field.holds.get(living.uuid());
    if (held == null) {
      EffectInstance wither = living.effect(WITHER);
      NetherBurn.Sear sear = NetherBurn.state(living);
      held = new Hold(living.fireTicks(), Math.max(config.witherTicks, wither == null ? 0 : wither.durationTicks()),
          Math.max(config.searTicks, sear == null ? 0 : sear.ticksLeft()));
      field.holds.put(living.uuid(), held);
      cueMember(field.owner, living, config);
    }
    int burning = living.fireTicks();
    if (held.fire == 0 && burning > 0) {
      held.fire = burning;
    }
    if (held.fire > 0 && burning > 0) {
      living.setFireTicks(held.fire);
    }
    living.addEffect(EffectInstance.of(WITHER, held.wither, config.witherAmplifier));
    living.setEffectDuration(WITHER, held.wither);
    NetherBurn.sear(this, living, dps, held.sear, field.owner);
  }

  private void cueMember(PlayerRef owner, LivingRef living, Config config) {
    cue(living, new FxCue(NetherDeclarations.Cues.WITHERING_HOUR, FxArgs.builder().flag("member", true)
            .integer("ticks", config.memberCueTicks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(Particles.SOUL_FIRE_FLAME, 3, 0D, living.height() * 0.5D, 0D, 0.2D,
            0.01D));
  }

  private record Opened(Loc center, double radius, int ticks) {
  }

  /** What a creature in the field had running when it came in, kept constant while it stays. */
  private static final class Hold {
    private int fire;
    private final int wither;
    private final int sear;

    private Hold(int fire, int wither, int sear) {
      this.fire = fire;
      this.wither = wither;
      this.sear = sear;
    }
  }

  private static final class Field {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();
    private volatile @Nullable TaskHandle task;

    private Field(PlayerRef owner, Loc center, double radius) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
    }

    private boolean contains(Loc at) {
      return at.sameWorld(center) && at.distanceSquared(center) <= (radius + 1D) * (radius + 1D);
    }

    private void end() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      holds.clear();
    }
  }

  @ConfigDescription("Hostile creatures in your Frozen Moment field are withered, cannot heal and burn longer and harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra sear damage per second on hostile creatures in the field, at levels 1, 2 and 3.", impact = "Higher values kill held creatures faster.")
    double[] searDpsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Wither strength on hostile creatures in the field, 1 for Wither II.", impact = "Higher values wither them harder.")
    int witherAmplifier = 1;
    @ConfigDoc(value = "Wither strength on players in the field, 0 for Wither I.", impact = "Higher values wither enemy players harder.")
    int playerWitherAmplifier = 0;
    @ConfigDoc(value = "Wither length kept topped up while a creature is in the field, in ticks.", impact = "Higher values leave the wither running longer after it leaves.")
    int witherTicks = 40;
    @ConfigDoc(value = "Sear length kept topped up while a creature is in the field, in ticks.", impact = "Higher values keep the sear burning longer after it leaves.")
    int searTicks = 20;
    @ConfigDoc(value = "Ticks between field sweeps.", impact = "Lower values hold timers more tightly and cost more.")
    int checkTicks = 2;
    @ConfigDoc(value = "How long the still flame on a held creature draws, in ticks.", impact = "Higher values keep the flame visible longer.")
    int memberCueTicks = 40;
  }
}
