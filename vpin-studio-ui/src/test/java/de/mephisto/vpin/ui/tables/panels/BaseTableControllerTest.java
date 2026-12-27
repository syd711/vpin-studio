package de.mephisto.vpin.ui.tables.panels;

import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BaseTableControllerTest {

  private static class TestModel extends BaseLoadingModel<String, TestModel> {
    private TestModel(String bean) {
      super(bean);
    }

    @Override
    public boolean sameBean(String object) {
      return bean.equals(object);
    }

    @Override
    public void load() {
    }

    @Override
    public String getName() {
      return bean;
    }
  }

  private static class TestController extends BaseTableController<String, TestModel> {
    @Override
    protected TestModel toModel(String bean) {
      return new TestModel(bean);
    }
  }

  /**
   * The items of the table are a sorted view and can not be modified, the current filter must be kept.
   */
  @Test
  public void testRemoveModel() {
    TestController controller = new TestController();
    TestModel hidden = controller.toModel("hidden");
    TestModel removed = controller.toModel("removed");
    TestModel kept = controller.toModel("kept");
    controller.models.addAll(List.of(hidden, removed, kept));
    controller.filteredModels = new FilteredList<>(controller.models, m -> m != hidden);
    SortedList<TestModel> items = new SortedList<>(controller.filteredModels);

    assertThrows(UnsupportedOperationException.class, () -> items.remove(removed));
    controller.removeModel(removed);
    assertEquals(List.of(kept), items);
    assertEquals(List.of(hidden, kept), controller.models);
  }
}
