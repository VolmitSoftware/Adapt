package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Unarmed, second ability: killing a hostile mob with your bare hands warms your grip, and for a while
 * your pickaxe breaks stone and deepslate faster. A new kill refreshes the window; it never stacks.
 */
public final class WarmedGrip extends PairAbility<WarmedGrip.Config> {
  private static final String SLOT = "warmed-grip";
  private static final Rgb DUST = Rgb.of(0xA8A49C);
  private final Map<UUID, Window> windows = playerState();
  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());

  public WarmedGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().speedBonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || !victim.has(EntityTrait.MONSTER)
        || GolemKillCredit.isGolemKill(victim) || !killer.inventory().mainHand().isEmpty()
        || getActiveLevel(killer) <= 0 || Mutations.farmed(killer, victim)) {
      return;
    }
    fire(killer, victim, victim.location(), false);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!ItemKinds.isPickaxe(player.inventory().mainHand()) || !PickaxeSignals.boreStone(e.block().type())) {
      speed.end(player);
      return;
    }
    Window window = windows.get(player.uuid());
    if (window == null) {
      return;
    }
    if (window.endsAt() < System.currentTimeMillis()) {
      windows.remove(player.uuid());
      return;
    }
    if (player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      speed.apply(player, window.bonus(), 40L);
    }
    BlockPos struck = e.block().pos();
    if (!struck.equals(window.bitten())) {
      windows.put(player.uuid(), new Window(window.endsAt(), window.bonus(), struck));
      cue(e.block().center(), new FxCue(PickaxesDeclarations.CUE_WARM_GRIP_BITE, FxArgs.builder()
              .vector("direction", player.location().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> {
          });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long duration = byLevel(getConfig().durationMillisByLevel, use.level());
    windows.put(player.uuid(), new Window(System.currentTimeMillis() + duration,
        byLevel(getConfig().speedBonusByLevel, use.level()), null));
    Vec3 fist = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_STONE_DUST_ARMS, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(DUST, 0.5F), 3, fist.x(), fist.y(), fist.z(), 0.08D, 0.03D)
            .particle(Particles.dust(SkillMaterial.UNARMED_LINEN, 0.4F), 2, fist.x(), fist.y(), fist.z(), 0.08D, 0.02D)
            .sound(Id.minecraft("block.wool.hit"), 0.45F, 0.8F));
    return Outcome.lasting(player, (int) (duration / 50L));
  }

  /** An open window: when it ends, its speed bonus and the last block that shed dust in it. */
  record Window(long endsAt, double bonus, @Nullable BlockPos bitten) {
  }

  @ConfigDescription("A bare-hand kill of a hostile mob speeds your pickaxe on stone and deepslate for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the warmed grip lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the faster pickaxe longer.")
    long[] durationMillisByLevel = {20_000L, 35_000L, 50_000L};
    @ConfigDoc(value = "Extra pickaxe break speed on stone and deepslate at levels 1, 2 and 3.", impact = "Higher values mine stone faster.")
    double[] speedBonusByLevel = {0.2D, 0.35D, 0.5D};
  }
}
