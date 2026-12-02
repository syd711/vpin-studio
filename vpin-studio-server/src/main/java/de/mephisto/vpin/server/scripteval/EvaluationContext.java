package de.mephisto.vpin.server.scripteval;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ezylang.evalex.EvaluationException;
import com.ezylang.evalex.Expression;
import com.ezylang.evalex.config.ExpressionConfiguration;
import com.ezylang.evalex.data.EvaluationValue;
import com.ezylang.evalex.data.MapBasedDataAccessor;
import com.ezylang.evalex.operators.OperatorIfc;
import com.ezylang.evalex.parser.ASTNode;
import com.ezylang.evalex.parser.ParseException;
import com.ezylang.evalex.parser.Token;
import com.ezylang.evalex.parser.Token.TokenType;

/**
 * Evaluates VBScript expressions of a table script. Expressions that cannot be evaluated yet (undefined variables)
 * stay pending and are evaluated as soon as the variables they use are defined.
 * <ul>
 *   <li>Assignments are evaluated once, like in VBScript the variable gets a copy of the value. A new assignment
 *   of the variable replaces a still pending one ("last assignment wins").</li>
 *   <li>Plain expressions (the values the scanner is looking for) keep watching their variables once resolved,
 *   so their consumer always receives the latest value.</li>
 * </ul>
 */
public class EvaluationContext {
  private final static Logger LOG = LoggerFactory.getLogger(EvaluationContext.class);

  /** Safety net against cyclic re-evaluations */
  private final static int MAX_EVALUATIONS = 100_000;

  private final ScriptDataAccessor dataAccessor;
  private final ExpressionConfiguration configuration;
  /** Evaluates the pending expressions, an assignment of an undefined value is then registered as pending */
  private final LazyExpression backgroundExpression;
  /** Evaluates immediate expressions, without side effects on undefined values */
  private final Expression immediateExpression;
  /** The VBScript comparison operator, used for every = that is not an assignment */
  private final OperatorIfc equalsOperator;

  private final Set<String> undefinedVars = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

  /** Pending expressions in registration order, a list as equal ASTs can be registered several times */
  private final List<PendingExpression> pendingExpressions = new ArrayList<>();

  /** Variables whose value changed and whose watchers still have to be re-evaluated */
  private final Deque<String> changedVars = new ArrayDeque<>();
  private boolean evaluatingPending = false;

  /** A temporary storage that can be used to store values during the analysis */
  private final Map<String, Object> tempStorage = new HashMap<>();

  public EvaluationContext() {
    this.dataAccessor = new ScriptDataAccessor();

    // only keep the constants that exist in VBScript, e, pi or DT_* would shadow script variables
    Map<String, EvaluationValue> constants = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    for (String name : List.of("TRUE", "FALSE", "NULL")) {
      constants.put(name, ExpressionConfiguration.StandardConstants.get(name));
    }

    configuration = ExpressionConfiguration.builder()
      .dataAccessorSupplier(() -> dataAccessor)
      .defaultConstants(constants)
      .build()
      .withAdditionalFunctions(
        Map.entry("TO_ARRAY", new ToArrayFunction())
      )
      .withAdditionalOperators(
        Map.entry("&", new InfixConcatOperator()),
        Map.entry("=", new InfixAssignOperator())
      );

    equalsOperator = configuration.getOperatorDictionary().getInfixOperator("==");
    backgroundExpression = new LazyExpression(configuration);
    immediateExpression = new Expression("", configuration);
  }

  //------------------- Data accessor

  private class ScriptDataAccessor extends MapBasedDataAccessor {

    /**
     * Called for every assignment: by the assign operator and by {@link #setVarValue(String, Object)}.
     * A new assignment replaces any pending expression of the variable.
     */
    @Override
    public void setData(String variable, EvaluationValue value) {
      cancelPendingVar(variable);
      if (value.isExpressionNode()) {
        registerVarExpression(variable, value.getExpressionNode());
      }
      else {
        assign(variable, value);
      }
    }

    /**
     * Store the value and re-evaluate the pending expressions using the variable, if the value changed
     */
    void assign(String variable, EvaluationValue value) {
      EvaluationValue previous = getData(variable);
      super.setData(variable, value);
      if (value != null) {
        undefinedVars.remove(variable);
      }
      boolean changed = previous == null ? value != null
          : value == null || !Objects.equals(previous.getValue(), value.getValue());
      if (changed) {
        variableChanged(variable);
      }
    }
  }

  //------------------- Immediate evaluations

  private EvaluationValue evaluateExpression(String expressionString) {
    ASTNode subtree = null;
    try {
      subtree = parse(expressionString, true);
      return immediateExpression.evaluateSubtree(subtree);
    }
    catch (EvaluationException ee) {
      LOG.debug("Cannot evaluate {}: {}", expressionString, ee.getMessage());
      collectUndefinedVars(subtree);
      return null;
    }
    catch (ParseException pe) {
      LOG.debug("Cannot parse {}: {}", expressionString, pe.getMessage());
      return null;
    }
  }

  public BigDecimal evaluateNumber(String expressionString) {
    EvaluationValue ev = evaluateExpression(expressionString);
    return ev != null && !ev.isExpressionNode() ? ev.getNumberValue() : null;
  }

  public String evaluateString(String expressionString) {
    EvaluationValue ev = evaluateExpression(expressionString);
    return ev != null && !ev.isExpressionNode() ? toVBString(ev) : null;
  }

  /** VBScript displays up to 15 significant digits */
  private static final MathContext VB_DOUBLE = new MathContext(15);

  /**
   * Convert a value into a String like VBScript does: True/False, Null is an empty String,
   * numbers without trailing zeros and with 15 significant digits at most
   */
  public static String toVBString(EvaluationValue value) {
    if (value == null || value.isNullValue()) {
      return "";
    }
    if (value.isBooleanValue()) {
      return value.getBooleanValue() ? "True" : "False";
    }
    if (value.isNumberValue()) {
      BigDecimal number = value.getNumberValue().round(VB_DOUBLE).stripTrailingZeros();
      return number.signum() == 0 ? "0" : number.toPlainString();
    }
    return value.getStringValue();
  }

  public List<?> evaluateList(String expressionString) {
    EvaluationValue ev = evaluateExpression(expressionString);
    return ev != null && !ev.isExpressionNode() ? ev.getArrayValue() : null;
  }

  //------------------- Parsing

  /**
   * Parse the expression, then turn each = that is not an assignment into a comparison.
   * @param statement true when the expression is a statement, i.e. a top level = is an assignment
   */
  private ASTNode parse(String expressionString, boolean statement) throws ParseException {
    Expression e = new Expression(cleanExpression(expressionString), configuration);
    return rewriteAssignments(e.getAbstractSyntaxTree(), statement);
  }

  /**
   * VBScript uses = for assignments and comparisons. It is an assignment only at statement level,
   * or for each element of a Const list (wrapped in TO_ARRAY by the scanner), everywhere else it is a comparison.
   */
  private ASTNode rewriteAssignments(ASTNode node, boolean assignmentPosition) {
    Token token = node.getToken();
    boolean isAssign = token.getType() == TokenType.INFIX_OPERATOR && "=".equals(token.getValue());
    boolean isConstList = assignmentPosition && token.getType() == TokenType.FUNCTION && "TO_ARRAY".equalsIgnoreCase(token.getValue());

    if (isAssign && !assignmentPosition) {
      token = new Token(token.getStartPosition(), token.getValue(), TokenType.INFIX_OPERATOR, equalsOperator);
    }

    List<ASTNode> parameters = node.getParameters();
    ASTNode[] rewritten = new ASTNode[parameters.size()];
    boolean changed = token != node.getToken();
    for (int i = 0; i < parameters.size(); i++) {
      // the left part of an assignment is the variable, keep it as is
      rewritten[i] = isAssign && assignmentPosition && i == 0 ? parameters.get(i)
          : rewriteAssignments(parameters.get(i), isConstList);
      changed |= rewritten[i] != parameters.get(i);
    }
    return changed ? new ASTNode(token, rewritten) : node;
  }

  /**
   * Convert VBScript syntax into EvalEx syntax:
   * <ul>
   *   <li>hexadecimal literals <code>&amp;H1F</code> and <code>&amp;H1F&amp;</code> become <code>0x1F</code></li>
   *   <li>escaped quotes <code>""</code> in strings become <code>\"</code></li>
   *   <li>backslashes in strings are escaped</li>
   * </ul>
   * Only the code outside string literals is touched by the hex conversion.
   */
  static String cleanExpression(String expressionString) {
    StringBuilder b = new StringBuilder(expressionString.length() + 8);
    boolean inString = false;
    int len = expressionString.length();
    for (int i = 0; i < len; i++) {
      char c = expressionString.charAt(i);
      if (inString) {
        if (c == '"') {
          if (i + 1 < len && expressionString.charAt(i + 1) == '"') {
            b.append("\\\"");
            i++;
          }
          else {
            inString = false;
            b.append(c);
          }
        }
        else if (c == '\\') {
          b.append("\\\\");
        }
        else {
          b.append(c);
        }
      }
      else if (c == '"') {
        inString = true;
        b.append(c);
      }
      else if (c == '&' && i + 2 < len && (expressionString.charAt(i + 1) == 'H' || expressionString.charAt(i + 1) == 'h')
          && Character.digit(expressionString.charAt(i + 2), 16) >= 0) {
        b.append("0x");
        i += 2;
        while (i < len && Character.digit(expressionString.charAt(i), 16) >= 0) {
          b.append(expressionString.charAt(i));
          i++;
        }
        // the & suffix marks a Long literal, else step back to process the next char normally
        if (i >= len || expressionString.charAt(i) != '&') {
          i--;
        }
      }
      else {
        b.append(c);
      }
    }
    return b.toString();
  }

  //------------------- Temp storage

  @SuppressWarnings("unchecked")
  public <T> T getTempValue(String name) {
    return (T) tempStorage.get(name);
  }

  public void setTempValue(String name, Object value) {
    if (value == null) {
      tempStorage.remove(name);
    }
    else {
      tempStorage.put(name, value);
    }
  }

  @SuppressWarnings("unchecked")
  public <T> T removeTempValue(String name) {
    return (T) tempStorage.remove(name);
  }

  //------------------- Variables

  public boolean hasUndefinedVar() {
    return !undefinedVars.isEmpty();
  }

  /**
   * Check presence of an undefinedVars, in a case insensitive way
   */
  public boolean isUndefinedVar(String var) {
    return undefinedVars.contains(var);
  }

  @SuppressWarnings("unchecked")
  public <T> T getVarValue(String var) {
    EvaluationValue ev = dataAccessor.getData(var);
    return ev != null ? (T) ev.getValue() : null;
  }

  /**
   * Set the value for a variable, replaces a pending expression of the variable and triggers the re-evaluation
   * of the pending expressions using it
   */
  public void setVarValue(String var, Object value) {
    dataAccessor.setData(var, toEvaluationValue(value));
  }

  /**
   * Maps become structures with case insensitive member names, like VBScript objects
   */
  private EvaluationValue toEvaluationValue(Object value) {
    if (value instanceof Map<?, ?> map) {
      Map<String, EvaluationValue> structure = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      for (Map.Entry<?, ?> entry : map.entrySet()) {
        structure.put(String.valueOf(entry.getKey()), toEvaluationValue(entry.getValue()));
      }
      return EvaluationValue.structureValue(structure);
    }
    return EvaluationValue.of(value, configuration);
  }

  /**
   * Assign the expression to the variable, evaluated now or as soon as possible
   * @return false if the expression cannot be parsed, the variable is then unchanged
   */
  public boolean setVarExpression(String var, String varExp) {
    try {
      ASTNode subtree = parse(varExp, false);
      setVarExpression(var, subtree);
      return true;
    }
    catch (ParseException pe) {
      return false;
    }
  }

  public void setVarExpression(String var, ASTNode subtree) {
    dataAccessor.setData(var, EvaluationValue.expressionNodeValue(subtree));
  }

  private void registerVarExpression(String var, ASTNode subtree) {
    // like VBScript, the variable has no known value until the new expression is evaluated
    dataAccessor.assign(var, null);
    undefinedVars.remove(var);
    register(new PendingExpression(subtree, var, true, ev -> dataAccessor.assign(var, ev)));
  }

  private void cancelPendingVar(String var) {
    for (PendingExpression p : pendingExpressions) {
      if (p.var != null && p.var.equalsIgnoreCase(var)) {
        p.cancelled = true;
      }
    }
    pendingExpressions.removeIf(p -> p.cancelled);
  }

  private boolean hasPendingVar(String var) {
    for (PendingExpression p : pendingExpressions) {
      if (p.var != null && p.var.equalsIgnoreCase(var)) {
        return true;
      }
    }
    return false;
  }

  private void collectUndefinedVars(ASTNode subtree) {
    if (subtree != null) {
      for (String var : getAllVariablesForNode(subtree)) {
        if (dataAccessor.getData(var) == null && !hasPendingVar(var)) {
          undefinedVars.add(var);
        }
      }
    }
  }

  private Set<String> getAllVariablesForNode(ASTNode node) {
    Set<String> vars = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    collectVariables(node, vars);
    return vars;
  }

  private void collectVariables(ASTNode node, Set<String> vars) {
    Token token = node.getToken();
    if (token.getType() == TokenType.VARIABLE_OR_CONSTANT
        && !backgroundExpression.getConstants().containsKey(token.getValue())) {
      vars.add(token.getValue());
    }
    if (token.getOperatorDefinition() instanceof InfixAssignOperator && node.getParameters().size() == 2) {
      // the assigned variable is not used by the expression
      collectVariables(node.getParameters().get(1), vars);
      return;
    }
    if (token.getType() == TokenType.STRUCTURE_SEPARATOR) {
      // only the structure itself is a variable, the right part is a member
      if (!node.getParameters().isEmpty()) {
        collectVariables(node.getParameters().getFirst(), vars);
      }
      return;
    }
    for (ASTNode child : node.getParameters()) {
      collectVariables(child, vars);
    }
  }

  //------------------- Lazy evaluations

  /**
   * Parse the expression and evaluate it now or as soon as possible
   * @param consumer The consumer called with the evaluated value, again when the value changes
   * @return true if the expression could be parsed
   */
  private boolean onEvaluateExpression(String expressionString, Consumer<EvaluationValue> consumer) {
    try {
      ASTNode subtree = parse(expressionString, true);
      // an expression with assignments (Const lists) must not be re-evaluated, that would re-assign the variables
      register(new PendingExpression(subtree, null, containsAssignment(subtree), consumer));
      return true;
    }
    catch (ParseException pe) {
      return false;
    }
  }

  private void register(PendingExpression pending) {
    pending.vars = getAllVariablesForNode(pending.subtree);
    pendingExpressions.add(pending);
    if (!evaluate(pending)) {
      collectUndefinedVars(pending.subtree);
    }
    // expressions not using any variable will never change
    if (pending.resolved && pending.vars.isEmpty()) {
      pendingExpressions.remove(pending);
    }
  }

  private static boolean containsAssignment(ASTNode node) {
    if (node.getToken().getOperatorDefinition() instanceof InfixAssignOperator) {
      return true;
    }
    for (ASTNode child : node.getParameters()) {
      if (containsAssignment(child)) {
        return true;
      }
    }
    return false;
  }

  /**
   * @return true if the expression could be evaluated
   */
  private boolean evaluate(PendingExpression pending) {
    if (pending.cancelled) {
      return false;
    }
    EvaluationValue ev;
    try {
      ev = backgroundExpression.evaluateSubtree(pending.subtree);
    }
    catch (EvaluationException ee) {
      // not the time yet
      return false;
    }
    catch (RuntimeException e) {
      LOG.warn("Cannot evaluate expression: {}", e.getMessage());
      return false;
    }
    if (ev == null || ev.isExpressionNode() || pending.cancelled) {
      return false;
    }
    if (pending.once) {
      pending.cancelled = true;
      pendingExpressions.remove(pending);
    }
    if (!pending.resolved || !Objects.equals(pending.lastValue, ev.getValue())) {
      pending.resolved = true;
      pending.lastValue = ev.getValue();
      try {
        pending.consumer.accept(ev);
      }
      catch (RuntimeException e) {
        LOG.error("Consumer of evaluated expression failed: {}", e.getMessage(), e);
      }
    }
    return true;
  }

  private void variableChanged(String var) {
    changedVars.add(var);
    if (evaluatingPending) {
      return;
    }
    evaluatingPending = true;
    try {
      int count = 0;
      while (!changedVars.isEmpty()) {
        String changed = changedVars.poll();
        for (PendingExpression pending : new ArrayList<>(pendingExpressions)) {
          if (pending.vars.contains(changed)) {
            if (++count > MAX_EVALUATIONS) {
              LOG.warn("Too many re-evaluations, cyclic variable definitions ? Stopped at variable '{}'", changed);
              changedVars.clear();
              return;
            }
            evaluate(pending);
          }
        }
      }
    }
    finally {
      evaluatingPending = false;
    }
  }

  /**
   * Call the consumer when the context is able to evaluate the expression, and again when its value changes
   * @return true if the expression is valid
   */
  public boolean onEvaluateString(String expressionString, Consumer<String> consumer) {
    return onEvaluateExpression(expressionString, ev -> consumer.accept(toVBString(ev)));
  }

  /**
   * Call the consumer when the context is able to evaluate the expression, and again when its value changes
   * @return true if the expression is valid
   */
  public boolean onEvaluateNumber(String expressionString, Consumer<BigDecimal> consumer) {
    return onEvaluateExpression(expressionString, ev -> consumer.accept(ev.getNumberValue()));
  }

  public boolean onEvaluateList(String expressionString, Consumer<List<?>> consumer) {
    return onEvaluateExpression(expressionString, ev -> consumer.accept(ev.getArrayValue()));
  }

  //-------------------

  private static class PendingExpression {
    final ASTNode subtree;
    /** The assigned variable, null for a plain expression */
    final String var;
    /** true when the expression is evaluated only once */
    final boolean once;
    final Consumer<EvaluationValue> consumer;
    Set<String> vars;
    boolean resolved;
    boolean cancelled;
    Object lastValue;

    PendingExpression(ASTNode subtree, String var, boolean once, Consumer<EvaluationValue> consumer) {
      this.subtree = subtree;
      this.var = var;
      this.once = once;
      this.consumer = consumer;
    }
  }
}
