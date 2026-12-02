package de.mephisto.vpin.server.scripteval;

import com.ezylang.evalex.EvaluationException;
import com.ezylang.evalex.Expression;
import com.ezylang.evalex.data.EvaluationValue;
import com.ezylang.evalex.operators.AbstractOperator;
import com.ezylang.evalex.operators.InfixOperator;
import com.ezylang.evalex.parser.Token;

/**
 * VBScript string concatenation. Its precedence is between the arithmetic and the comparison operators:
 * <code>"a" &amp; 1 + 2</code> is <code>"a3"</code>.
 */
@InfixOperator(precedence = InfixConcatOperator.PRECEDENCE_CONCAT)
public class InfixConcatOperator extends AbstractOperator {

  /** between OPERATOR_PRECEDENCE_COMPARISON (10) and OPERATOR_PRECEDENCE_ADDITIVE (20) */
  public static final int PRECEDENCE_CONCAT = 15;

  @Override
  public EvaluationValue evaluate(Expression expression, Token operatorToken, EvaluationValue... operands) throws EvaluationException {
    EvaluationValue leftOperand = operands[0];
    EvaluationValue rightOperand = operands[1];
    return expression.convertValue(EvaluationContext.toVBString(leftOperand) + EvaluationContext.toVBString(rightOperand));
  }

}
