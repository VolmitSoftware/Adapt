package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneFishWhisperer;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneFishersFantasy;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Seaborne, first ability: Angler golems roll Fisher's Fantasy on their catches at part of your
 * chance, the extra fish riding home with the catch, and with Fish Whisperer fish come to their bobbers sooner.
 */
public final class FortuneAnglers extends PairAbility<FortuneAnglers.Config> {
  private static final List<Id> CATCHES = List.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"));
  private final GolemWorkSpeed.Source speed = new GolemWorkSpeed.Source() {
    @Override
    public String id() {
      return "golemancy-seaborne-fortune-anglers";
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      return waitMultiplier(handle);
    }
  };

  public FortuneAnglers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
    requires(SeaborneFishersFantasy.ID);
    GolemWorkSpeed.register(speed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shorterWaitByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    GolemWorkSpeed.unregister(speed);
    super.unregister();
  }

  double waitMultiplier(GolemHandle handle) {
    if (!Golems.runs(handle, GolemCoreType.ANGLER)) {
      return 1D;
    }
    PlayerRef owner = Golems.owner(handle);
    int level = owner == null ? 0 : getActiveLevel(owner);
    return level <= 0 || Golems.level(SeaborneFishWhisperer.ID, owner) <= 0 ? 1D : 1D - byLevel(getConfig().shorterWaitByLevel, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.FISH.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.ANGLER) && getActiveLevel(e.owner()) > 0) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    int fantasy = Golems.level(SeaborneFishersFantasy.ID, use.player());
    double chance = getConfig().chancePerFantasyLevel * fantasy * byLevel(getConfig().shareByLevel, use.level());
    if (golem == null || !Golems.awake(golem) || fantasy <= 0 || ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    Id fish = CATCHES.get(ThreadLocalRandom.current().nextInt(CATCHES.size()));
    List<String> carried = new ArrayList<>(golem.state().carried());
    carried.add(GolemState.encodeItem(AdaptApi.platform().host().items().create(fish)));
    golem.setCarriedEncoded(carried);
    SeaborneFishersFantasy.bonusCatchFx(this, golem.entity().location(), use.player(), fantasy);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Angler golems roll Fisher's Fantasy on their catches and, with Fish Whisperer, wait less for a bite.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Fisher's Fantasy chance the golem rolls at levels 1, 2 and 3.", impact = "Higher values give more extra catches.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How much shorter the golem waits for a bite with Fish Whisperer at levels 1, 2 and 3.", impact = "Higher values fish faster.")
    double[] shorterWaitByLevel = {0.15D, 0.3D, 0.45D};
    @ConfigDoc(value = "Chance per Fisher's Fantasy level of one extra catch.", impact = "Higher values give more extra catches.")
    double chancePerFantasyLevel = 0.08D;
  }
}
