package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Axes, second ability: an iron or bone golem's punch leaves Sunder on what it hits and sweeps a share
 * of the blow through the cone in front of it. Every third punch on one mob is a Heavy Blow that launches it and
 * doubles the cone.
 */
public final class GolemCleave extends PairAbility<GolemCleave.Config> {
  private static final int MAX_NICKS = 3;
  private static final Id CHAIN_BREAK = Id.minecraft("block.chain.break");
  private static final Id AXE_STRIP = Id.minecraft("item.axe.strip");
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");
  private static final Id IRON_NUGGET = Id.minecraft("iron_nugget");
  private static final Id ANVIL_LAND = Id.minecraft("block.anvil.land");
  private final Map<Streak, Run> streaks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> heavyUntil = new ConcurrentHashMap<>();
  private static final ThreadLocal<Boolean> CLEAVING = ThreadLocal.withInitial(() -> false);
  private static final ThreadLocal<LivingRef> SHREDDED = new ThreadLocal<>();
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("golem-cleave-sunder"), SHREDDED::set,
      (PlayerRef owner) -> { });

  public GolemCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().sunderCapByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().coneShareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().heavyEvery, 0), 3);
  }

  @Override
  public void unregister() {
    marks.clear();
    streaks.clear();
    heavyUntil.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (CLEAVING.get()) {
      return;
    }
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || (hit.golem().body() != GolemBody.IRON && hit.golem().body() != GolemBody.BONE)
        || hit.other() instanceof PlayerRef || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef primary = use.target();
    if (e == null || primary == null || !(e.damager() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    AxeSunder sunder = PairAbility.owned(AxeSunder.ID, AxeSunder.class);
    int sunderLevel = Golems.level(sunder, owner);
    double shred = Math.max(getConfig().shredPerStack, sunderLevel > 0 ? sunder.getShredPerStack(sunderLevel) : 0D);
    SHREDDED.remove();
    marks.apply(owner, primary, byLevel(getConfig().sunderCapByLevel, use.level()), shred, getConfig().toughnessShredRatio,
        getConfig().sunderTicks);
    if (SHREDDED.get() != null) {
      SHREDDED.remove();
      sundered(owner, golem, primary, marks.stacks(primary));
    }
    boolean heavy = heavyBlow(golem, primary);
    int level = use.level();
    double halfArc = getConfig().coneDegrees / 2D * (heavy ? getConfig().heavyArcScale : 1D);
    double share = byLevel(getConfig().coneShareByLevel, level);
    List<LivingRef> swept = e.damage() > 0D
        ? cone(owner, golem, primary, getConfig().coneRange, halfArc, getConfig().targetCap) : List.of();
    double damage = e.damage() * share;
    for (LivingRef target : swept) {
      AdaptApi.scheduler().runEntity(target, () -> {
        CLEAVING.set(true);
        try {
          target.damage(damage, golem);
        } finally {
          CLEAVING.set(false);
        }
      });
    }
    if (heavy && !TargetRules.isBoss(primary) && !TargetRules.claimed(primary)) {
      AdaptApi.scheduler().runEntity(primary, () -> primary.setVelocity(primary.velocity().withY(getConfig().launchVelocity)));
    }
    if (!swept.isEmpty() || heavy) {
      cleaveFx(owner, golem, swept, getConfig().coneRange, halfArc, heavy);
    }
    return Outcome.INSTANT;
  }

  /** Counts this punch on the target; true on every {@code heavyEvery}th within the window, at most once per mob per window. */
  private boolean heavyBlow(MobRef golem, LivingRef target) {
    long now = System.currentTimeMillis();
    long window = getConfig().heavyWindowMillis;
    Streak key = new Streak(golem.uuid(), target.uuid());
    Run run = streaks.get(key);
    int count = run == null || now - run.since() > window ? 1 : run.count() + 1;
    long since = run == null || now - run.since() > window ? now : run.since();
    if (count < getConfig().heavyEvery) {
      streaks.put(key, new Run(count, since));
      if (streaks.size() > 256) {
        streaks.values().removeIf((Run old) -> now - old.since() > window);
      }
      return false;
    }
    streaks.remove(key);
    Long until = heavyUntil.get(target.uuid());
    if (until != null && now < until) {
      return false;
    }
    heavyUntil.put(target.uuid(), now + window);
    if (heavyUntil.size() > 256) {
      heavyUntil.values().removeIf((Long at) -> at <= now);
    }
    return true;
  }

  /** The sweep through the cone: one cue at the golem's feet carrying its yaw and up to three contact points. */
  private void cleaveFx(PlayerRef owner, MobRef golem, List<LivingRef> swept, double radius, double halfArc, boolean heavy) {
    Loc feet = golem.location();
    Vec3 anchor = feet.position();
    double height = golem.height();
    FxArgs.Builder args = FxArgs.builder().number("yaw", feet.yaw()).number("radius", radius).number("half", halfArc)
        .number("height", height).flag("heavy", heavy);
    List<Vec3> contacts = new ArrayList<>();
    List<BlockStateRef> grounds = new ArrayList<>();
    for (int index = 0; index < Math.min(MAX_NICKS, swept.size()); index++) {
      LivingRef target = swept.get(index);
      Vec3 at = target.location().position();
      Vec3 toward = flat(anchor.subtract(at));
      Vec3 contact = at.add(0D, target.height() * 0.6D, 0D).add(toward.lengthSquared() < 1.0E-6D ? Vec3.ZERO : toward.normalize().multiply(0.3D));
      Loc below = target.location().add(0D, -0.5D, 0D);
      BlockRef ground = below.world().blockAt(below.blockX(), below.blockY(), below.blockZ());
      boolean solid = ground != null && ground.type() != null && !ground.type().path().endsWith("air");
      args.vector("t" + index, contact.subtract(anchor));
      if (solid) {
        args.id("g" + index, ground.type());
      }
      contacts.add(contact.subtract(anchor));
      grounds.add(solid ? ground.state() : null);
    }
    Vec3 facing = flat(feet.direction()).lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat(feet.direction()).normalize();
    cue(feet, new FxCue(GolemancyDeclarations.CUE_GOLEM_CLEAVE, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          fx.particle(Particles.SWEEP_ATTACK, 2, facing.x() * 1.2D, height * 0.45D, facing.z() * 1.2D, 0.2D, 0D);
          for (int index = 0; index < contacts.size(); index++) {
            Vec3 contact = contacts.get(index);
            fx.particle(Particles.CRIT, 2, contact.x(), contact.y(), contact.z(), 0.1D, 0.1D);
            BlockStateRef ground = grounds.get(index);
            if (ground != null) {
              Vec3 foot = swept.get(index).location().position().subtract(anchor);
              fx.particle(Particles.blockCrack(ground), 2, foot.x(), foot.y() + 0.1D, foot.z(), 0.15D, 0.05D);
            }
          }
          fx.sound(AXE_SCRAPE, 0.4F, 1.25F);
          if (heavy) {
            fx.sound(ANVIL_LAND, 0.3F, 1.2F);
          }
        });
  }

  /** A stack took hold on {@code target}: flakes of what it wears leave the side facing the golem. */
  private void sundered(PlayerRef owner, MobRef golem, LivingRef target, int stacks) {
    ItemRef worn = worn(target);
    Vec3 from = golem.location().position();
    FxArgs.Builder args = FxArgs.builder().vector("from", from).integer("stacks", Math.max(1, stacks)).number("height", target.height());
    if (worn != null) {
      args.id("armor", worn.type());
    }
    boolean metal = worn != null && !worn.type().path().startsWith("leather") && !worn.type().path().startsWith("turtle");
    cue(target.location(), new FxCue(GolemancyDeclarations.CUE_GOLEM_SUNDER, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          Vec3 side = flat(from.subtract(target.location().position()));
          Vec3 out = side.lengthSquared() < 1.0E-6D ? Vec3.ZERO : side.normalize().multiply(0.3D);
          ItemRef shown = worn != null ? worn : AdaptApi.platform().host().items().create(IRON_NUGGET, 1);
          fx.particle(Particles.itemCrack(shown), 6, out.x(), target.height() * 0.6D, out.z(), 0.12D, 0.05D)
              .particle(Particles.CRIT, 2, out.x(), target.height() * 0.6D, out.z(), 0.1D, 0.1D)
              .sound(metal ? CHAIN_BREAK : AXE_STRIP, 0.4F, metal ? 0.9F : 1.2F);
        });
  }

  /** The chest piece {@code target} wears, else its first other armour piece, else null. */
  private static @Nullable ItemRef worn(LivingRef target) {
    ItemRef chest = target.equipment(EquipmentSlot.CHEST);
    if (chest != null && !chest.isEmpty()) {
      return chest;
    }
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef item = slot.isArmor() ? target.equipment(slot) : null;
      if (item != null && !item.isEmpty()) {
        return item;
      }
    }
    return null;
  }

  private List<LivingRef> cone(PlayerRef owner, MobRef golem, LivingRef primary, double radius, double halfArc, int cap) {
    List<LivingRef> swept = new ArrayList<>();
    if (radius <= 0D) {
      return swept;
    }
    Vec3 facing = flat(golem.location().direction()).normalize();
    double cosine = Math.cos(Math.toRadians(halfArc));
    for (EntityRef near : golem.nearbyEntities(radius, radius, radius)) {
      if (swept.size() >= cap) {
        break;
      }
      if (!(near instanceof LivingRef mob) || near instanceof PlayerRef || mob.uuid().equals(primary.uuid()) || mob.isDead()
          || mob.tameOwner() != null || Golems.of(mob).isPresent() || !canPVE(owner, mob)) {
        continue;
      }
      Vec3 toward = flat(mob.location().position().subtract(golem.location().position()));
      if (toward.length() <= radius && (toward.length() < 1.0E-3D || facing.dot(toward.normalize()) >= cosine)) {
        swept.add(mob);
      }
    }
    return swept;
  }

  private record Streak(UUID golem, UUID target) {
  }

  private record Run(int count, long since) {
  }

  private static Vec3 flat(Vec3 v) {
    return new Vec3(v.x(), 0D, v.z());
  }

  @ConfigDescription("Iron and bone golem punches leave Sunder on what they hit and sweep a share of the blow through a cone; every third punch on a mob launches it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Sunder stacks golem punches build on one target at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderCapByLevel = {4, 5, 6};
    @ConfigDoc(value = "Share of the punch the mobs in the cone take at levels 1, 2 and 3.", impact = "Higher values sweep harder.")
    double[] coneShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Armor removed per Sunder stack when you have not learned Sunder; with Sunder your own value is used, at least this much.", impact = "Higher values strip more armor per stack.")
    double shredPerStack = 1D;
    @ConfigDoc(value = "Share of the armor shred also taken from armor toughness.", impact = "Higher values also strip toughness.")
    double toughnessShredRatio = 0.5D;
    @ConfigDoc(value = "Ticks the golem's Sunder stacks last.", impact = "Higher values keep armor stripped longer.")
    int sunderTicks = 160;
    @ConfigDoc(value = "Width of the cone in front of the golem, in degrees.", impact = "Higher values catch mobs farther to the side.")
    double coneDegrees = 90D;
    @ConfigDoc(value = "Blocks in front of the golem the cone reaches.", impact = "Higher values sweep farther mobs.")
    double coneRange = 3D;
    @ConfigDoc(value = "Most mobs one punch sweeps besides the target.", impact = "Higher values let one punch hit bigger crowds.")
    int targetCap = 12;
    @ConfigDoc(value = "Punches on one mob that make the last one a Heavy Blow.", impact = "Lower values launch mobs sooner.")
    int heavyEvery = 3;
    @ConfigDoc(value = "Milliseconds the punches of a Heavy Blow must fall within, and the least time between two Heavy Blows on one mob.", impact = "Higher values forgive slow punches but space Heavy Blows out.")
    long heavyWindowMillis = 4_000L;
    @ConfigDoc(value = "Upward speed a Heavy Blow gives the mob; 0.55 lifts it about 1.5 blocks.", impact = "Higher values launch it higher.")
    double launchVelocity = 0.55D;
    @ConfigDoc(value = "Factor a Heavy Blow widens the cone by.", impact = "Higher values sweep a wider arc.")
    double heavyArcScale = 2D;
  }
}
