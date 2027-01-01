package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.ItemRegistrations;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.ref.WeakReference;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** When the catalog's item index is reused, rebuilt and let go. */
class EngineCatalogTest {
  private static final int LOOKUPS = 1_000;

  private final AddonLifecycle addons = mock(AddonLifecycle.class);
  private final SkillRegistry registry = mock(SkillRegistry.class);
  private final List<Skill<?>> skills = new ArrayList<>();
  private final AtomicLong revision = new AtomicLong(1L);
  private final EngineCatalog catalog = new EngineCatalog(addons);
  private List<CustomItem.Definition<?>> registered = List.of();

  @BeforeEach
  void run() {
    doAnswer(ignored -> registered).when(addons).registeredItems();
    doReturn(registry).when(addons).registry();
    stub(registry);
  }

  @Test
  void theFirstDefinitionOfAnIdWinsInListingOrder() {
    CustomItem.Definition<?> crate = item("crate");
    CustomItem.Definition<?> hammer = item("hammer");
    CustomItem.Definition<?> tongs = item("tongs");
    registered = List.of(crate);
    skills.add(skill(items(hammer, item("crate"))));
    skills.add(skill(items(item("hammer")), items(tongs, item("crate"))));

    assertThat(catalog.items()).containsExactly(crate, hammer, tongs);
    assertThat(catalog.item(crate.id())).containsSame(crate);
    assertThat(catalog.item(hammer.id())).containsSame(hammer);
    assertThat(catalog.item(tongs.id())).containsSame(tongs);
    assertThat(catalog.item(Id.of("smithy", "nothing"))).isEmpty();
    assertThat(catalog.item(null)).isEmpty();
  }

  @Test
  void repeatedLookupsReadNoSkillOrAdaptationAgain() {
    CustomItem.Definition<?> hammer = item("hammer");
    CountedItems listed = new CountedItems(hammer);
    skills.add(skill(listed));
    List<CustomItem.Definition<?>> first = catalog.items();
    int reads = listed.reads;
    assertThat(reads).isPositive();

    for (int lookup = 0; lookup < LOOKUPS; lookup++) {
      assertThat(catalog.item(hammer.id())).containsSame(hammer);
    }

    assertThat(catalog.items()).isSameAs(first);
    assertThat(listed.reads).isEqualTo(reads);
    verify(registry, times(1)).getAllSkills();
  }

  @Test
  void aNewRevisionReplacesAndRemovesItems() {
    CustomItem.Definition<?> first = item("hammer");
    CustomItem.Definition<?> second = item("hammer");
    skills.add(skill(items(first)));
    assertThat(catalog.item(first.id())).containsSame(first);

    skills.set(0, skill(items(second)));
    revision.incrementAndGet();
    assertThat(catalog.item(first.id())).containsSame(second);

    skills.clear();
    revision.incrementAndGet();
    assertThat(catalog.item(first.id())).isEmpty();
  }

  @Test
  void addonItemsChangeWithoutANewRevision() {
    CustomItem.Definition<?> crate = item("crate");
    assertThat(catalog.item(crate.id())).isEmpty();

    registered = List.of(crate);
    assertThat(catalog.item(crate.id())).containsSame(crate);

    registered = List.of();
    assertThat(catalog.item(crate.id())).isEmpty();
  }

  @Test
  void anItemRegisteredLaterTakesItsPlaceWithoutANewRevision() {
    CustomItem.Definition<?> hammer = item("hammer");
    CustomItem.Definition<?> earlier = item("hammer");
    List<CustomItem.Definition<?>> leading = items();
    skills.add(skill(leading, items(hammer)));
    assertThat(catalog.item(hammer.id())).containsSame(hammer);

    leading.add(earlier);
    ItemRegistrations.changed();

    assertThat(catalog.item(hammer.id())).containsSame(earlier);
    assertThat(catalog.items()).containsExactly(earlier);
  }

  @Test
  void anotherRegistryAtTheSameRevisionIsReadAgain() {
    CustomItem.Definition<?> hammer = item("hammer");
    skills.add(skill(items(hammer)));
    assertThat(catalog.item(hammer.id())).isPresent();

    SkillRegistry next = mock(SkillRegistry.class);
    stub(next);
    skills.clear();
    doReturn(next).when(addons).registry();

    assertThat(catalog.item(hammer.id())).isEmpty();
  }

  @Test
  void aThreadInsideARegistryChangeReadsLiveItemsAndKeepsNone() {
    CustomItem.Definition<?> hammer = item("hammer");
    CustomItem.Definition<?> tongs = item("tongs");
    skills.add(skill(items(hammer)));
    List<CustomItem.Definition<?>> before = catalog.items();

    synchronized (registry) {
      skills.add(skill(items(tongs)));
      assertThat(catalog.item(tongs.id())).containsSame(tongs);
      skills.remove(1);
      assertThat(catalog.item(tongs.id())).isEmpty();
    }

    assertThat(catalog.items()).isSameAs(before);
  }

  @Test
  void forgettingReleasesRemovedItems() throws InterruptedException {
    WeakReference<Object> removed = indexThenRemove();

    catalog.forget();

    assertReleased(removed);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anIndexBuiltDuringAChangeIsNotKept(boolean activated) throws InterruptedException {
    doAnswer(ignored -> {
      List<Skill<?>> read = List.copyOf(skills);
      if (activated) {
        revision.incrementAndGet();
      } else {
        ItemRegistrations.changed();
      }
      catalog.forget();
      return read;
    }).when(registry).getAllSkills();

    assertReleased(indexThenRemove());
  }

  @Test
  void adaptationsReadWhileASwapFailsAreNotServedAgain() {
    Skill<?> replaced = skill(items());
    Skill<?> live = skill(items());
    Adaptation<?> current = live.getAdaptations().getFirst();
    skills.add(replaced);
    doAnswer(ignored -> {
      List<Skill<?>> read = List.copyOf(skills);
      if (skills.set(0, live) == replaced) {
        ItemRegistrations.changed();
        catalog.forget();
      }
      return read;
    }).when(registry).getAllSkills();
    catalog.adaptations();

    assertThat(catalog.adaptation(current.getId()).orElseThrow()).isSameAs(current);
    assertThat(catalog.adaptations().getFirst()).isSameAs(current);
  }

  /** Looks an item up, then drops every reference to it but the catalog's. */
  private WeakReference<Object> indexThenRemove() {
    CustomItem.Definition<?> hammer = item("hammer");
    List<CustomItem.Definition<?>> listed = items(hammer);
    skills.add(skill(listed));
    assertThat(catalog.item(hammer.id()).isPresent()).isTrue();
    skills.clear();
    listed.clear();
    return new WeakReference<>(hammer);
  }

  private static void assertReleased(WeakReference<Object> reference) throws InterruptedException {
    for (int attempt = 0; attempt < 100 && reference.get() != null; attempt++) {
      System.gc();
      Thread.sleep(10L);
    }
    assertThat(reference.get()).isNull();
  }

  private void stub(SkillRegistry target) {
    doAnswer(ignored -> revision.get()).when(target).getCatalogRevision();
    doAnswer(ignored -> List.copyOf(skills)).when(target).getAllSkills();
  }

  /** A skill with one adaptation per list; the lists stay live, as those of a real adaptation do. */
  @SafeVarargs
  private static Skill<?> skill(List<CustomItem.Definition<?>>... lists) {
    List<Adaptation<?>> adaptations = new ArrayList<>();
    for (List<CustomItem.Definition<?>> listed : lists) {
      Adaptation<?> adaptation = mock(Adaptation.class);
      doReturn(listed).when(adaptation).getItems();
      doReturn(Id.of("smithy", "part_" + adaptations.size())).when(adaptation).getId();
      adaptations.add(adaptation);
    }
    Skill<?> skill = mock(Skill.class);
    doReturn(adaptations).when(skill).getAdaptations();
    return skill;
  }

  private static List<CustomItem.Definition<?>> items(CustomItem.Definition<?>... definitions) {
    return new ArrayList<>(List.of(definitions));
  }

  private static CustomItem.Definition<?> item(String name) {
    return CustomItem.builder(Id.of("smithy", name), Id.minecraft("paper")).build();
  }

  /** One adaptation's items, counting every size and element read. */
  private static final class CountedItems extends AbstractList<CustomItem.Definition<?>> {
    private final CustomItem.Definition<?> item;
    private int reads;

    private CountedItems(CustomItem.Definition<?> item) {
      this.item = item;
    }

    @Override
    public CustomItem.Definition<?> get(int index) {
      reads++;
      return item;
    }

    @Override
    public int size() {
      reads++;
      return 1;
    }
  }
}
