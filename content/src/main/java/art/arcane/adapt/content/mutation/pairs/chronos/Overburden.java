package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Chronos leading Excavation, second ability: Earth Mover cast at your own Frozen Moment field lifts a copy of the
 * ground under each pinned mob and holds it overhead in stopped time; when the field ends the clods fall. No block is
 * removed. A player in the field gets one visible clod that lands on a short fuse at half damage.
 */
public final class Overburden extends PairAbility<Overburden.Config> {
  public static final Id CUE = Id.adapt("chronos/overburden");
  static final int LIFT = 0;
  static final int HANG = 1;
  static final int DROP = 2;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id GRAVEL_FALL = Id.minecraft("block.gravel.fall");

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Map<StasisKit.Field, List<Clod>> clods = new ConcurrentHashMap<>();
  private final Set<StasisKit.Field> cast = ConcurrentHashMap.newKeySet();
  private final Set<UUID> locked = ConcurrentHashMap.newKeySet();
  private final Set<Clod> live = ConcurrentHashMap.newKeySet();

  public Overburden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
    requires(ChronosStasisField.ID, ExcavationEarthMover.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxClodsByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    ExcavationEarthMover.onCast(getId(), this::cast);
  }

  @Override
  public void unregister() {
    ExcavationEarthMover.onCast(getId(), (PlayerRef player, Loc at) -> {
    });
    for (Clod clod : live) {
      clod.remove();
    }
    live.clear();
    clods.clear();
    locked.clear();
    super.unregister();
  }

  private void opened(StasisKit.Field field) {
    field.onEnd(() -> {
      cast.remove(field);
      List<Clod> held = clods.remove(field);
      if (held != null) {
        drop(field, held);
      }
    });
  }

  private void cast(PlayerRef player, Loc origin) {
    if (!fields.any() || getActiveLevel(player) <= 0) {
      return;
    }
    Loc at = player.location();
    for (StasisKit.Field field : fields.live(player.uuid())) {
      double reach = field.radius() + getConfig().castRangeFromRim;
      if (!cast.contains(field) && at.sameWorld(field.center()) && at.distanceSquared(field.center()) <= reach * reach) {
        fire(player, null, field.center(), false, field);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    StasisKit.Field field = context(StasisKit.Field.class);
    if (field == null || field.ended() || !cast.add(field)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int cap = byLevel(getConfig().maxClodsByLevel, use.level());
    List<Clod> held = new CopyOnWriteArrayList<>();
    for (LivingRef mob : StasisKit.pinned(this, field, StasisKit.MAX_PINNED)) {
      if (held.size() >= cap) {
        break;
      }
      if (!locked.contains(mob.uuid()) && canPVE(owner, mob.location())) {
        Clod clod = lift(owner, mob);
        if (clod != null) {
          held.add(clod);
        }
      }
    }
    for (PlayerRef target : players(owner, field)) {
      Clod clod = lift(owner, target);
      if (clod != null) {
        AdaptApi.scheduler().runAt(clod.at, () -> landOnPlayer(owner, clod), Math.max(1L, getConfig().playerLeadTicks));
      }
    }
    if (held.isEmpty()) {
      return live.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
    }
    clods.put(field, held);
    AdaptApi.scheduler().runAt(field.center(), () -> hang(field, held), getConfig().hangCueTicks);
    return Outcome.QUIET;
  }

  /** A clod copied from the natural soft ground under {@code target}, or null when that ground gives none. */
  private @Nullable Clod lift(PlayerRef owner, LivingRef target) {
    Loc feet = target.location();
    BlockRef ground = feet.world().blockAt(feet.blockX(), feet.blockY() - 1, feet.blockZ());
    if (!soft(ground) || XpProvenance.wasPlaced(ground) || !canBlockBreak(owner, ground.location())) {
      return null;
    }
    BlockStateRef state = ground.state();
    Loc at = new Loc(feet.world(), feet.x(), feet.y() + getConfig().hangHeight, feet.z());
    Clod clod = new Clod(target, ground.type(), at, display(at, state));
    live.add(clod);
    locked.add(target.uuid());
    show(owner, clod, LIFT, false);
    return clod;
  }

  private @Nullable BlockDisplayRef display(Loc at, BlockStateRef state) {
    try {
      BlockDisplayRef display = at.world().spawnBlockDisplay(at.add(-0.5D, 0D, -0.5D), state, (BlockDisplayRef made) -> {
        made.setPersistent(false);
        made.setGravity(false);
        made.setInvulnerable(true);
        made.setSilent(true);
        made.setShadowRadius(0F);
        made.setTransform(turned(0D, 0D));
      });
      if (display != null) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(getConfig().turnTicks);
        display.setTransform(turned(Math.PI / 2D, 0D));
      }
      return display;
    } catch (RuntimeException unsupported) {
      return null;
    }
  }

  /** While the field stands each clod stays over its mob and its shadow ring is redrawn. */
  private void hang(StasisKit.Field field, List<Clod> held) {
    if (field.ended() || clods.get(field) != held) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    for (Clod clod : held) {
      clod.follow(getConfig().hangHeight);
      if (owner != null) {
        show(owner, clod, HANG, false);
      }
    }
    AdaptApi.scheduler().runAt(field.center(), () -> hang(field, held), getConfig().hangCueTicks);
  }

  private void drop(StasisKit.Field field, List<Clod> held) {
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    if (owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0) {
      for (Clod clod : held) {
        clod.remove();
        forget(clod);
      }
      return;
    }
    int level = getActiveLevel(owner);
    for (Clod clod : held) {
      clod.fall(getConfig().dropTicks, getConfig().hangHeight);
    }
    AdaptApi.scheduler().runAt(field.center(), () -> {
      for (int i = 0; i < held.size(); i++) {
        Clod clod = held.get(i);
        clod.remove();
        forget(clod);
        LivingRef mob = clod.target;
        show(owner, clod, DROP, i == held.size() - 1);
        if (!mob.isValid() || mob.isDead() || !canPVE(owner, mob.location())) {
          continue;
        }
        double damage = ExcavationEarthMover.scaledDamage(owner, byLevel(getConfig().damageByLevel, level));
        if (TargetRules.isBoss(mob)) {
          damage *= getConfig().bossShare;
        }
        AbilityDamage.deal(mob, damage, owner);
        mob.addEffect(EffectInstance.of(SLOWNESS, byLevel(getConfig().slowTicksByLevel, level),
            getConfig().slowAmplifier));
      }
    }, Math.max(1L, getConfig().dropTicks));
  }

  /** The player's clod lands on its fuse: it misses one who stepped out of the ring and one behind a raised shield. */
  private void landOnPlayer(PlayerRef owner, Clod clod) {
    clod.remove();
    forget(clod);
    LivingRef target = clod.target;
    show(owner, clod, DROP, false);
    if (!(target instanceof PlayerRef player) || !player.isOnline() || player.isDead() || player.isBlocking()) {
      return;
    }
    Loc feet = player.location();
    double dx = feet.x() - clod.at.x();
    double dz = feet.z() - clod.at.z();
    if ((dx * dx) + (dz * dz) > getConfig().ringRadius * getConfig().ringRadius || !canPVP(owner, feet)) {
      return;
    }
    int level = Math.max(1, getActiveLevel(owner));
    double damage = ExcavationEarthMover.scaledDamage(owner, byLevel(getConfig().damageByLevel, level))
        * getConfig().playerShare;
    AbilityDamage.deal(player, damage, owner);
  }

  private List<PlayerRef> players(PlayerRef owner, StasisKit.Field field) {
    List<PlayerRef> found = new ArrayList<>();
    Loc center = field.center();
    double radius = field.radius();
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof PlayerRef)) {
      if (entity instanceof PlayerRef player && !player.uuid().equals(owner.uuid()) && field.contains(player.location())
          && !locked.contains(player.uuid()) && canPVP(owner, player.location())) {
        found.add(player);
      }
    }
    return found;
  }

  private void show(PlayerRef owner, Clod clod, int phase, boolean last) {
    Loc ground = new Loc(clod.at.world(), clod.at.x(), clod.at.y() - getConfig().hangHeight, clod.at.z());
    FxArgs args = FxArgs.builder().integer("phase", phase).id("block", clod.ground).number("hang", getConfig().hangHeight)
        .number("ring", getConfig().ringRadius).flag("last", last).build();
    BlockStateRef state = AdaptApi.platform().host().items().blockState(clod.ground);
    cue(ground, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
      if (phase == LIFT) {
        fx.particle(Particles.blockCrack(state), getConfig().fallbackDust, 0, 0.1D, 0, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.6F, 0.9F);
      } else if (phase == HANG) {
        fx.ring(Particles.ASH, getConfig().ringRadius, getConfig().fallbackDust, 0.05D);
      } else {
        fx.particle(Particles.blockCrack(state), getConfig().fallbackDust * 2, 0, 0.1D, 0, 0.5D, 0.1D)
            .sound(GRAVEL_FALL, 0.9F, 0.8F);
        if (last) {
          fx.sound(Sounds.BLOCK_ANVIL_LAND, 0.25F, 0.7F);
        }
      }
    });
  }

  private void forget(Clod clod) {
    live.remove(clod);
    locked.remove(clod.target.uuid());
  }

  /** A quarter turn about the block's own centre, lowered by {@code drop}. */
  static Transform turned(double radians, double drop) {
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    Vec3 turnedCentre = new Vec3((0.5D * cos) + (0.5D * sin), 0.5D, (-0.5D * sin) + (0.5D * cos));
    Vec3 translation = new Vec3(0.5D - turnedCentre.x(), -drop, 0.5D - turnedCentre.z());
    return new Transform(translation, Quat.axisAngle(0F, 1F, 0F, (float) radians), new Vec3(1D, 1D, 1D), Quat.IDENTITY);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  private static final class Clod {
    private final LivingRef target;
    private final Id ground;
    private final @Nullable BlockDisplayRef display;
    private volatile Loc at;

    private Clod(LivingRef target, Id ground, Loc at, @Nullable BlockDisplayRef display) {
      this.target = target;
      this.ground = ground;
      this.at = at;
      this.display = display;
    }

    private void follow(double hang) {
      Loc feet = target.location();
      Loc over = new Loc(feet.world(), feet.x(), feet.y() + hang, feet.z());
      if (!over.sameWorld(at) || over.distanceSquared(at) < 0.0625D) {
        return;
      }
      at = over;
      if (display != null && display.isValid()) {
        display.teleport(over.add(-0.5D, 0D, -0.5D), TeleportCause.PLUGIN);
      }
    }

    private void fall(int ticks, double hang) {
      if (display != null && display.isValid()) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(Math.max(1, ticks));
        display.setTransform(turned(Math.PI / 2D, hang));
      }
    }

    private void remove() {
      if (display != null && display.isValid()) {
        display.remove();
      }
    }
  }

  private boolean soft(BlockRef ground) {
    Id type = ground.type();
    return type.isMinecraft() && getConfig().softGround.contains(type.path());
  }

  @ConfigDescription("Earth Mover cast at your own stasis field hangs a clod of ground over every mob it holds; the clods fall when the field ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most clods one cast lifts over pinned mobs at levels 1, 2 and 3.", impact = "Higher values hit more of the crowd.")
    int[] maxClodsByLevel = {6, 9, 12};
    @ConfigDoc(value = "Damage each clod deals before Earth Mover's shovel scaling, at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Ticks of Slowness a clod leaves at levels 1, 2 and 3.", impact = "Higher values hold the crowd longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Slowness amplifier a clod leaves; 2 is Slowness III.", impact = "Higher values slow harder.")
    int slowAmplifier = 2;
    @ConfigDoc(value = "Blocks above its target a clod hangs.", impact = "Higher values hang clods higher.")
    double hangHeight = 3D;
    @ConfigDoc(value = "Blocks outside a field's rim the caster may stand and still cast at it.", impact = "Higher values let you cast from further away.")
    double castRangeFromRim = 8D;
    @ConfigDoc(value = "Ticks a clod over a player hangs before it lands.", impact = "Higher values give players longer to dodge.")
    int playerLeadTicks = 30;
    @ConfigDoc(value = "Share of the clod damage a player takes.", impact = "Higher values hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Share of the clod damage a boss takes.", impact = "Higher values hit bosses harder.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "Blocks from the clod's column a player must step to dodge it.", impact = "Higher values make the clod harder to dodge.")
    double ringRadius = 1D;
    @ConfigDoc(value = "Ticks the clods take to fall when the field ends.", impact = "Higher values show a slower fall.")
    int dropTicks = 4;
    @ConfigDoc(value = "Ticks a clod takes for its slow quarter turn.", impact = "Higher values turn slower.")
    int turnTicks = 200;
    @ConfigDoc(value = "Ticks between redraws of the shadow rings while the clods hang.", impact = "Lower values redraw more often.")
    int hangCueTicks = 20;
    @ConfigDoc(value = "Block ids, without the minecraft prefix, of the natural soft ground a clod can be lifted from.", impact = "Adding ids lets more ground give clods.")
    List<String> softGround = new ArrayList<>(List.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol",
        "mycelium", "sand", "red_sand", "gravel", "clay", "mud", "snow_block", "soul_soil", "soul_sand"));
    @ConfigDoc(value = "Dust bits a plain viewer sees per clod moment.", impact = "Higher values show thicker dust.")
    int fallbackDust = 6;
  }
}
