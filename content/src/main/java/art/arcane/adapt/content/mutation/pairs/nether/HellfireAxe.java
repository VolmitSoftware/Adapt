package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Axes, second ability: where a Worldsplitter throw smashes down, the ground burns. The field is a sear
 * zone drawn with effects only, never fire blocks; each player has one live field, a new landing replaces it, and a
 * creature standing in several fields takes the strongest only. Creatures the axe strikes on its way back are seared.
 */
public final class HellfireAxe extends PairAbility<HellfireAxe.Config> {
  static final String FIELD_SLOT = "hellfire_axe";
  private static final Id LAVA_POP = Id.minecraft("block.lava.pop");
  private static final Id FIRE_AMBIENT = Id.minecraft("block.fire.ambient");

  private final Map<UUID, PackScene> rings = new ConcurrentHashMap<>();
  private Subscription impacts = Subscription.NONE;

  public HellfireAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("campfire"));
    requires(Worldsplitter.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    impacts.cancel();
    impacts = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
        if (getActiveLevel(owner) > 0) {
          fire(owner, null, impact, false, new Landing(impact));
        }
      }

      @Override
      public void returned(PlayerRef owner, List<LivingRef> passed) {
        if (!passed.isEmpty() && getActiveLevel(owner) > 0) {
          fire(owner, null, owner.location(), false, new Return(passed));
        }
      }
    });
  }

  @Override
  public void unregister() {
    impacts.cancel();
    impacts = Subscription.NONE;
    for (PackScene ring : rings.values()) {
      ring.close();
    }
    rings.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().dpsByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 0), 3);
    statLore(v, Format.duration(getConfig().returnSearTicks * 50L, 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PackScene ring = rings.remove(e.player().uuid());
    if (ring != null) {
      ring.close();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing != null) {
      return burn(use.player(), use.level(), landing.impact());
    }
    Return back = context(Return.class);
    if (back == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double dps = byLevel(getConfig().dpsByLevel, use.level());
    int seared = 0;
    for (LivingRef target : back.passed()) {
      double share = target instanceof PlayerRef ? getConfig().playerDpsShare : 1D;
      if (!target.isDead() && NetherBurn.sear(this, target, dps * share, getConfig().returnSearTicks, player)) {
        seared++;
        cue(target, new FxCue(NetherDeclarations.Cues.HELLFIRE_AXE, FxArgs.builder().flag("seared", true)
                .integer("ticks", getConfig().returnSearTicks).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
                .particle(Particles.SOUL_FIRE_FLAME, 3, 0D, target.height() * 0.5D, 0D, 0.25D, 0.01D));
      }
    }
    return seared > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Opens the player's field at {@code impact}, putting out the one before it. */
  private Outcome burn(PlayerRef player, int level, Loc impact) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    int ticks = byLevel(getConfig().durationTicksByLevel, level);
    NetherKit.searField(this, player, FIELD_SLOT, new NetherKit.Disc(impact, radius), byLevel(getConfig().dpsByLevel, level),
        ticks, getConfig().periodTicks, (LivingRef living) -> true);
    PackScene old = rings.remove(player.uuid());
    if (old != null && !old.closed()) {
      old.end(5, 1.2D);
    }
    FxCue field = new FxCue(NetherDeclarations.Cues.HELLFIRE_AXE, FxArgs.builder()
        .number("radius", radius)
        .integer("ticks", ticks)
        .text("owner", player.uuid().toString())
        .build());
    cue(impact, field, FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> {
      fallback.ring(Particles.SOUL_FIRE_FLAME, radius, Math.max(8, (int) Math.round(radius * 5D)), 0.1D)
          .particle(Particles.LAVA, 4, 0D, 0.2D, 0D, radius * 0.4D, 0D)
          .particle(Particles.LARGE_SMOKE, 3, 0D, 0.5D, 0D, radius * 0.3D, 0.02D)
          .chord(FIRE_AMBIENT, 0.6F, 0.8F, LAVA_POP, 0.5F, 1F);
      ring(player, impact, radius, ticks);
    });
    return Outcome.QUIET;
  }

  /** Pack holders: a scorched ember ring the size of the field for its life. */
  private void ring(PlayerRef player, Loc impact, double radius, int ticks) {
    PackScene ring = PackScene.open(this, impact.add(0D, 0.05D, 0D), 48D, ticks + 6, FxKind.FUNCTIONAL, player, 0.3D);
    if (ring == null) {
      return;
    }
    ring.part(PackLook.EMBER_RING, SkillMaterial.NETHER_SOUL, Vec3.ZERO, new Vec3(radius * 2D, 0.05D, radius * 2D),
        Quat.IDENTITY, 0D);
    ring.start(4, ticks);
    ring.later(Math.max(1, ticks - 5), () -> ring.end(5, 1.1D));
    PackScene replaced = rings.put(player.uuid(), ring);
    if (replaced != null && replaced != ring && !replaced.closed()) {
      replaced.end(5, 1.2D);
    }
  }

  private record Landing(Loc impact) {
  }

  private record Return(List<LivingRef> passed) {
  }

  @ConfigDescription("Where a Worldsplitter throw lands, the ground burns for a few seconds and sears whatever stands in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the burning ground, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long the ground burns, in ticks, at levels 1, 2 and 3.", impact = "Higher values hold the area longer.")
    int[] durationTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Damage per second to creatures in the field and to those the returning axe sears, at levels 1, 2 and 3.", impact = "Higher values burn harder.")
    double[] dpsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks between the field's damage pulses; each pulse deals the damage of that many ticks.", impact = "Lower values hurt in smaller, more frequent steps and cost more server time.")
    int periodTicks = 10;
    @ConfigDoc(value = "How long creatures struck by the returning axe are seared, in ticks.", impact = "Higher values burn them longer.")
    int returnSearTicks = 60;
    @ConfigDoc(value = "Share of the return sear a player takes.", impact = "Higher values make the return sear stronger in PvP.")
    double playerDpsShare = 0.5D;
  }
}
