package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Enchanting, second ability: a hit with a Fire Aspect weapon makes you count as burning for Magma
 * Skin for a few seconds, so its bonus damage lands without you being on fire.
 */
public final class KindledBlade extends PairAbility<KindledBlade.Config> {
  static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private final Map<UUID, Long> kindledUntil = new ConcurrentHashMap<>();

  public KindledBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().kindledMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherMagmaRetort.isMelee(e.cause())) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null || NetherKit.burning(hit.attacker())) {
      return;
    }
    PlayerRef player = hit.attacker();
    Long until = kindledUntil.get(player.uuid());
    if (until != null && until > System.currentTimeMillis()) {
      scorch(e, hit, player);
      return;
    }
    if (hit.mainHand() != null && hit.mainHand().enchantmentLevel(FIRE_ASPECT) > 0) {
      fire(player, hit.target(), hit.target().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    kindledUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().kindledMillisByLevel, use.level());
    kindledUntil.put(player.uuid(), System.currentTimeMillis() + millis);
    e.setDamage(e.damage() + NetherKit.magmaBonus(player));
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.BLADE_FLAME, FxArgs.builder().integer("stacks", 3).build(),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, () -> {
          ElementLooks.flamesRig(this, player.location(), 0.5D, 0.9D, false, 12, FxKind.FUNCTIONAL, player);
          fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.ITEM_FIRECHARGE_USE, 0.4F, 1.4F);
        });

    return Outcome.lasting(player, (int) (millis / 50L));
  }

  private void scorch(EntityDamageByEntityEvent e, Adaptation.MeleeContext hit, PlayerRef player) {
    e.setDamage(e.damage() + NetherKit.magmaBonus(player));
    cue(hit.target().location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.SCALD, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 4, 0.3D));
  }

  @ConfigDescription("Fire Aspect hits make you count as burning for Magma Skin for a short time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you count as burning after a Fire Aspect hit, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep Magma Skin's bonus up longer.")
    long[] kindledMillisByLevel = {3000L, 4000L, 5000L};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
