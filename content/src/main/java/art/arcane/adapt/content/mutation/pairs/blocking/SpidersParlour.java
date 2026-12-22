package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Herbalism, third ability: a perfect guard catches whatever struck your shield in a cobweb at its
 * feet, and any shot your shield blocks webs the archer where it stands. Players are only slowed. Each attacker is
 * webbed at most once in a while, and the web drops nothing.
 */
public final class SpidersParlour extends ShieldAbility<SpidersParlour.Config> {
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPIT = Id.minecraft("block.cobweb.place");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "blocking-herbalism-spiders-parlour");
  private final Map<UUID, Long> webbed = new ConcurrentHashMap<>();

  public SpidersParlour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"), Hook.PARRY, Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    webbed.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().meleeHoldTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().archerHoldTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.f(byLevel(getConfig().archerRangeByLevel, level), 0), 3);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && hit.damager() instanceof ProjectileRef) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (attacker == null || hit == null || !attacker.isValid() || attacker.isDead() || !TargetRules.harmable(this, p, attacker)) {
      return Outcome.MISSED;
    }
    boolean shot = hit.damager() instanceof ProjectileRef;
    int level = use.level();
    Loc from = p.location();
    if (!attacker.location().sameWorld(from)
        || (shot && from.distance(attacker.location()) > byLevel(getConfig().archerRangeByLevel, level))) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Long until = webbed.get(attacker.uuid());
    if (until != null && now < until) {
      return Outcome.MISSED;
    }
    if (attacker instanceof PlayerRef) {
      attacker.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
    } else if (!web(p, attacker, shot ? byLevel(getConfig().archerHoldTicksByLevel, level)
        : byLevel(getConfig().meleeHoldTicksByLevel, level))) {
      return Outcome.MISSED;
    }
    if (webbed.size() > getConfig().maxTracked) {
      webbed.clear();
    }
    webbed.put(attacker.uuid(), now + getConfig().spacingTicks);
    strands(p, attacker);
    return Outcome.INSTANT;
  }

  /** A cobweb at the attacker's feet for {@code ticks}, through the journaled terrain; false when no cell took it. */
  private boolean web(PlayerRef p, LivingRef attacker, int ticks) {
    Loc at = attacker.location();
    BlockRef cell = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    TemporaryTerrain.BlockChange change = new TemporaryTerrain.BlockChange(cell,
        AdaptApi.platform().host().items().blockState(COBWEB));
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 0, false, true, null);
    return terrain.place(p, List.of(change), ticks, rules) != null;
  }

  private void strands(PlayerRef p, LivingRef attacker) {
    int flight = getConfig().strandTicks;
    Vec3 shield = GuardFx.shieldOffset(p);
    GuardFx.cue(this, (EntityRef) p, BlockingDeclarations.CUE_SPIDERS_PARLOUR, FxArgs.builder()
            .entity("target", attacker.uuid()).integer("ticks", flight).build(), FxPriority.COMBAT, p, (FxEmitter fx) -> fx
        .dustBurst(SkillMaterial.BLOCKING_GLASS, 4, 0.3D, 0.6F)
        .sound(SPIT, 0.5F, 1.6F));
    Vec3 hit = attacker.location().position().subtract(p.location().position());
    GuardFx.packFlight(this, p.location(), p, PackLook.STREAK, SkillMaterial.BLOCKING_GLASS, 0.3D,
        GuardFx.facing(hit.withY(0)), flight, (PlayerRef viewer) -> true, shield, hit.add(0D, attacker.height() * 0.3D, 0D));
  }

  @ConfigDescription("A perfect guard webs what struck your shield in a cobweb at its feet, and any shot your shield blocks webs the archer where it stands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a melee attacker is held at levels 1, 2 and 3.", impact = "Higher values hold attackers longer.")
    int[] meleeHoldTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Ticks an archer is held at levels 1, 2 and 3.", impact = "Higher values hold archers longer.")
    int[] archerHoldTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Farthest an archer can be webbed from you at levels 1, 2 and 3, in blocks.", impact = "Higher values reach archers farther away.")
    double[] archerRangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Ticks before the same attacker can be webbed again.", impact = "Lower values web the same attacker more often.")
    long spacingTicks = 80L;
    @ConfigDoc(value = "Ticks of slowness a player gets instead of a web.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier a player gets, 2 for Slowness III.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Ticks the strands take to reach the attacker on screen.", impact = "Lower values show the web faster.")
    int strandTicks = 6;
    @ConfigDoc(value = "Most attackers remembered for the spacing timer.", impact = "Higher values keep more timers.")
    int maxTracked = 256;
  }
}
