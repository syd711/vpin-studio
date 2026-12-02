package de.mephisto.vpin.server.exporter;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;

import java.beans.PropertyDescriptor;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * The readable properties of a bean class as export columns, sorted by property name.
 * <p>
 * {@link File} properties are exported as "true"/"false" (the file exists), so their header gets the suffix
 * "Exists" (e.g. "POVFileExists").
 */
public class BeanColumns<T> {
  private final static Logger LOG = LoggerFactory.getLogger(BeanColumns.class);

  public static final String FILE_SUFFIX = "Exists";

  private final List<Column> columns = new ArrayList<>();

  private record Column(String header, String property, Method getter) {
  }

  private BeanColumns() {
  }

  /**
   * No columns at all.
   */
  public static <T> BeanColumns<T> none() {
    return new BeanColumns<>();
  }

  /**
   * @param ignored property names that are not exported; a File property can be ignored by its property name or by
   *                its header name
   */
  public BeanColumns(@NonNull Class<T> beanClass, @NonNull Collection<String> ignored) {
    List<PropertyDescriptor> descriptors = new ArrayList<>(List.of(BeanUtils.getPropertyDescriptors(beanClass)));
    descriptors.sort(Comparator.comparing(PropertyDescriptor::getName));
    for (PropertyDescriptor descriptor : descriptors) {
      Method getter = descriptor.getReadMethod();
      String name = descriptor.getName();
      if (getter == null || "class".equals(name) || ignored.contains(name)) {
        continue;
      }
      Class<?> type = descriptor.getPropertyType();
      String header = type != null && File.class.isAssignableFrom(type) ? name + FILE_SUFFIX : name;
      if (ignored.contains(header)) {
        continue;
      }
      columns.add(new Column(header, name, getter));
    }
  }

  @NonNull
  public List<String> getHeaders() {
    return columns.stream().map(Column::header).toList();
  }

  public boolean isEmpty() {
    return columns.isEmpty();
  }

  /**
   * Returns one cell per column, an empty cell when the bean is null or the getter fails.
   */
  @NonNull
  public List<String> getValues(@Nullable T bean) {
    List<String> values = new ArrayList<>(columns.size());
    for (Column column : columns) {
      String value = "";
      if (bean != null) {
        try {
          value = ExportEntityConverter.convert(column.getter().invoke(bean));
        }
        catch (Exception e) {
          LOG.debug("Failed to read export property \"{}\" of {}: {}", column.property(), bean, e.getMessage());
        }
      }
      values.add(value);
    }
    return values;
  }
}
