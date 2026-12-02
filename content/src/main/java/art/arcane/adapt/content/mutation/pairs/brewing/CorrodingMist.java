package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Axes, third ability: enemies standing in a lingering cloud you threw slowly gain Sunder stacks, up to
 * a share of Sunder's cap, while they stay inside.
 */
public final class CorrodingMist extends PairAbility<CorrodingMist.Config> {
  private static final Id FLECKS = LayerLook.declare(Id.adapt("brewing/corroded"), LayerLook.crack(LayerLook.Anchor.CHEST));
  private final CloudFields clouds = new CloudFields();
  private final Set<UUID> fields = ConcurrentHashMap.newKeySet();
  private final AxeSunderMarks corrosion = new AxeSunderMarks(this, Id.adapt("corroding-mist-sunder"),
      (LivingRef target) -> {
      }, (PlayerRef player) -> {
      });
  private final Map<UUID, Long> lastStack = new ConcurrentHashMap<>();

  public CorrodingMist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().everyMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().capShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!e.isCancelled() && e.source() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0 && !e.affected().isEmpty()) {
      fire(thrower, null, e.cloud().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AreaEffectCloudApplyEvent e = context(AreaEffectCloudApplyEvent.class);
    AxeSunder sunder = PairAbility.owned(AxeSunder.ID, AxeSunder.class);
    if (e == null || sunder == null || !sunder.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int sunderLevel = Math.max(1, Brews.parentLevel(sunder, player));
    int cap = Math.max(1, (int) Math.round(sunder.getMaxStacks(sunderLevel) * byLevel(getConfig().capShareByLevel, use.level())));
    long every = byLevel(getConfig().everyMillisByLevel, use.level());
    long now = System.currentTimeMillis();
    lastStack.values().removeIf((Long at) -> now - at > every * 10L);
    int stacked = 0;
    List<LivingRef> affected = e.affected();
    if (fields.add(e.cloud().uuid())) {
      clouds.open(e.cloud().location(), 3.0D, 600, Rgb.of(0x7A9A3A), false);
    }
    for (LivingRef target : affected) {
      if (target.uuid().equals(player.uuid()) || now - lastStack.getOrDefault(target.uuid(), 0L) < every) {
        continue;
      }
      lastStack.put(target.uuid(), now);
      corrosion.apply(player, target, cap, sunder.getShredPerStack(sunderLevel), getConfig().toughnessRatio,
          (int) (every / 50L) * 3);
      if (LayerPort.current().available()) {
        LayerPort.current().show(target, LayerSpec.of(FLECKS).tint(Rgb.of(0x7A9A3A)).forTicks((int) (every / 50L) * 3));
      }
      stacked++;
    }
    return stacked > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Enemies in your lingering clouds slowly gain Sunder stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between stacks at levels 1, 2 and 3, in milliseconds.", impact = "Lower values eat armor faster.")
    long[] everyMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Share of Sunder's stack cap the cloud can reach at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    double[] capShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of each stack's armor shred also taken from toughness.", impact = "Higher values bite harder through tough armor.")
    double toughnessRatio = 0.5D;
  }
}
