package dev.verloren.midnight.inspection;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.PsiTreeUtil;
import dev.verloren.midnight.lexer.CompactTokenSets;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import dev.verloren.midnight.parser.CompactElementTypes;
import dev.verloren.midnight.psi.*;
import dev.verloren.midnight.type.CompactNumericLiteralType;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import dev.verloren.midnight.type.CompactUintType;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Static inspection verifying type compatibility in Compact expressions and control statements.
 *
 * <h3>Inspection Coverage & Type Checks</h3>
 * <ul>
 *   <li><b>Control Flow Conditions:</b> Condition expressions in {@code if} statements and ternary operators
 *       must evaluate to {@link CompactPrimitiveType#BOOLEAN}.</li>
 *   <li><b>Logical Operators:</b> Operands of logical {@code &&} and {@code ||} must evaluate to {@code Boolean}.</li>
 *   <li><b>Relational Operators:</b> Relational operators ({@code <}, {@code <=}, {@code >}, {@code >=}) cannot
 *       be applied to {@code Boolean} values. Operands must be unsigned integers or numeric literals.</li>
 *   <li><b>Equality Operators:</b> Equality operators ({@code ==}, {@code !=}) compare assignable or mutually
 *       unsigned numeric types.</li>
 *   <li><b>Arithmetic Operators:</b> Arithmetic operations ({@code +}, {@code -}, {@code *}, {@code /}, {@code %})
 *       cannot be applied to {@code Boolean} values.</li>
 *   <li><b>Local Variable Initializers:</b> Initializer expressions in {@code const} variable bindings must be
 *       assignable to the declared type annotation.</li>
 *   <li><b>Return Statements:</b> Values in {@code return} statements must match the enclosing callable's
 *       annotated return type (or {@code Void}).</li>
 *   <li><b>Ternary Branches:</b> The true and false branches of ternary expressions must have mutually compatible types.</li>
 * </ul>
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li><b>Read Action Mandatory:</b> Executes within {@code @RequiresReadLock} on daemon worker threads.</li>
 * </ul>
 *
 * @see dev.verloren.midnight.type.CompactType
 * @see dev.verloren.midnight.type.CompactTypeInferenceUtil
 */
public class CompactTypeMismatchInspection extends LocalInspectionTool {

  @Override
  public String getStaticDescription() {
    return "Reports basic type mismatches in Compact expressions, conditions, and declarations.";
  }

  @Override
  public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
    return new PsiElementVisitor() {
      @Override
      public void visitElement(@NotNull PsiElement element) {
        if (element instanceof PsiErrorElement || PsiTreeUtil.getParentOfType(element, PsiErrorElement.class) != null) {
          return;
        }

        if (element instanceof CompactBinaryExprImpl binaryExpr) {
          checkBinaryExpr(binaryExpr, holder);
        } else if (element instanceof CompactUnaryExprImpl unaryExpr) {
          checkUnaryExpr(unaryExpr, holder);
        } else if (element instanceof CompactTernaryExpr ternaryExpr) {
          checkTernaryExpr(ternaryExpr, holder);
        } else if (element.getNode().getElementType() == CompactElementTypes.IF_STATEMENT) {
          checkIfStatement(element, holder);
        } else if (element instanceof CompactConstBindingImpl constBinding) {
          checkConstBinding(constBinding, holder);
        } else if (element.getNode().getElementType() == CompactElementTypes.RETURN_STATEMENT) {
          checkReturnStatement(element, holder);
        } else if (element instanceof CompactCastExprImpl castExpr) {
          CompactCastAndCallValidator.checkCastExpr(castExpr, holder);
        } else if (element instanceof CompactCallExprImpl callExpr) {
          CompactCastAndCallValidator.checkCallExpr(callExpr, holder);
        }
      }
    };
  }

  /**
   * Verifies that ternary condition is Boolean and branch types are compatible.
   */
  private static void checkTernaryExpr(@NotNull CompactTernaryExpr ternaryExpr, @NotNull ProblemsHolder holder) {
    CompactExpression condition = ternaryExpr.getCondition();
    if (condition != null) {
      CompactType condType = condition.getType();
      if (!CompactPrimitiveType.UNKNOWN.equals(condType) && !CompactPrimitiveType.BOOLEAN.equals(condType)) {
        holder.registerProblem(
            condition,
            "Boolean expected in ternary condition, got '" + condType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    }

    CompactExpression thenBranch = ternaryExpr.getThenBranch();
    CompactExpression elseBranch = ternaryExpr.getElseBranch();
    if (thenBranch != null && elseBranch != null) {
      CompactType thenType = thenBranch.getType();
      CompactType elseType = elseBranch.getType();
      if (!CompactPrimitiveType.UNKNOWN.equals(thenType)
          && !CompactPrimitiveType.UNKNOWN.equals(elseType)
          && !thenType.isAssignableTo(elseType)
          && !elseType.isAssignableTo(thenType)) {
        holder.registerProblem(
            ternaryExpr,
            "Type mismatch in ternary branches: '" + thenType.name() + "' and '" + elseType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    }
  }

  /**
   * Verifies that return statement expressions match the callable's return type signature.
   */
  private static void checkReturnStatement(@NotNull PsiElement returnStatement, @NotNull ProblemsHolder holder) {
    PsiElement enclosing = PsiTreeUtil.getParentOfType(
        returnStatement,
        CompactCircuitDefinition.class,
        CompactWitnessDeclaration.class,
        CompactConstructorDeclaration.class
    );
    if (enclosing == null) {
      return;
    }

    CompactType expectedType = CompactPsiUtil.getCallableReturnType(enclosing);
    if (CompactPrimitiveType.UNKNOWN.equals(expectedType)) {
      return;
    }

    CompactExpression returnExpr = PsiTreeUtil.findChildOfType(returnStatement, CompactExpression.class);
    boolean isVoidExpected = "Void".equalsIgnoreCase(expectedType.name());

    if (returnExpr == null) {
      if (!isVoidExpected) {
        holder.registerProblem(
            returnStatement,
            "Missing return value of type '" + expectedType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
      return;
    }

    CompactType actualType = returnExpr.getType();
    if (CompactPrimitiveType.UNKNOWN.equals(actualType)) {
      return;
    }

    boolean isVoidActual = "Void".equalsIgnoreCase(actualType.name());
    if (isVoidExpected) {
      if (!isVoidActual) {
        holder.registerProblem(
            returnExpr,
            "Type mismatch: expected 'Void', got '" + actualType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    } else if (!actualType.isAssignableTo(expectedType)) {
      holder.registerProblem(
          returnExpr,
          "Type mismatch: expected '" + expectedType.name() + "', got '" + actualType.name() + "'",
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING
      );
    }
  }

  /**
   * Verifies that the condition in an if statement evaluates to Boolean.
   */
  private static void checkIfStatement(@NotNull PsiElement ifStatement, @NotNull ProblemsHolder holder) {
    CompactExpression condition = PsiTreeUtil.findChildOfType(ifStatement, CompactExpression.class);
    if (condition == null) {
      return;
    }

    CompactBlock block = PsiTreeUtil.findChildOfType(ifStatement, CompactBlock.class);
    if (PsiTreeUtil.isAncestor(block, condition, false)) {
      return;
    }

    CompactType condType = condition.getType();
    if (!CompactPrimitiveType.UNKNOWN.equals(condType) && !CompactPrimitiveType.BOOLEAN.equals(condType)) {
      holder.registerProblem(
          condition,
          "Boolean expected in 'if' condition, got '" + condType.name() + "'",
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING
      );
    }
  }

  /**
   * Verifies that local const variable initializers match declared type annotations.
   */
  private static void checkConstBinding(@NotNull CompactConstBindingImpl constBinding, @NotNull ProblemsHolder holder) {
    CompactTypeElement declaredTypeElement = getDeclaredTypeElement(constBinding);

    CompactExpression initializer = constBinding.getInitializer();
    if (declaredTypeElement == null || initializer == null) {
      return;
    }

    CompactType declaredType = declaredTypeElement.getType();
    CompactType initType = initializer.getType();

    if (!CompactPrimitiveType.UNKNOWN.equals(declaredType)
        && !CompactPrimitiveType.UNKNOWN.equals(initType)
        && !initType.isAssignableTo(declaredType)) {
      holder.registerProblem(
          initializer,
          "Type mismatch: expected '" + declaredType.name() + "', got '" + initType.name() + "'",
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING
      );
    }
  }

  /**
   * Extracts the explicit type element from a const binding pattern.
   */
  private static @Nullable CompactTypeElement getDeclaredTypeElement(@NonNull CompactConstBindingImpl constBinding) {
    CompactTypeElement declaredTypeElement = null;
    for (PsiElement child : constBinding.getChildren()) {
      if (child.getNode().getElementType() == CompactElementTypes.OPTIONALLY_TYPED_PATTERN
          || child.getNode().getElementType() == CompactElementTypes.TYPED_PATTERN) {
        for (PsiElement sub : child.getChildren()) {
          if (sub instanceof CompactTypeElement && !(sub instanceof CompactPatternImpl)) {
            declaredTypeElement = (CompactTypeElement) sub;
            break;
          }
        }
      }
    }
    return declaredTypeElement;
  }

  /**
   * Evaluates operand types for binary expressions based on operator category.
   */
  private static void checkBinaryExpr(@NotNull CompactBinaryExprImpl binaryExpr, @NotNull ProblemsHolder holder) {
    CompactExpression[] children = PsiTreeUtil.getChildrenOfType(binaryExpr, CompactExpression.class);
    if (children == null || children.length < 2) {
      return;
    }

    ASTNode operatorNode = binaryExpr.getNode().findChildByType(CompactTokenSets.OPERATORS);
    if (operatorNode == null) {
      return;
    }

    IElementType operator = operatorNode.getElementType();
    CompactType leftType = children[0].getType();
    CompactType rightType = children[1].getType();

    if (operator == CompactTokenTypes.ANDAND || operator == CompactTokenTypes.OROR) {
      if (!CompactPrimitiveType.UNKNOWN.equals(leftType) && !CompactPrimitiveType.BOOLEAN.equals(leftType)) {
        holder.registerProblem(
            children[0],
            "Boolean expected, got '" + leftType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
      if (!CompactPrimitiveType.UNKNOWN.equals(rightType) && !CompactPrimitiveType.BOOLEAN.equals(rightType)) {
        holder.registerProblem(
            children[1],
            "Boolean expected, got '" + rightType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    } else if (operator == CompactTokenTypes.EQEQ || operator == CompactTokenTypes.NEQ) {
      if (!CompactPrimitiveType.UNKNOWN.equals(leftType)
          && !CompactPrimitiveType.UNKNOWN.equals(rightType)
          && !areTypesEqualityComparable(leftType, rightType)) {
        holder.registerProblem(
            binaryExpr,
            "Cannot compare '" + leftType.name() + "' with '" + rightType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    } else if (operator == CompactTokenTypes.LT || operator == CompactTokenTypes.LTE ||
               operator == CompactTokenTypes.GT || operator == CompactTokenTypes.GTE) {
      if (CompactPrimitiveType.BOOLEAN.equals(leftType)) {
        holder.registerProblem(
            children[0],
            "Relational operator not applicable to 'Boolean'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
      if (CompactPrimitiveType.BOOLEAN.equals(rightType)) {
        holder.registerProblem(
            children[1],
            "Relational operator not applicable to 'Boolean'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
      if (!CompactPrimitiveType.UNKNOWN.equals(leftType)
          && !CompactPrimitiveType.UNKNOWN.equals(rightType)
          && !CompactPrimitiveType.BOOLEAN.equals(leftType)
          && !CompactPrimitiveType.BOOLEAN.equals(rightType)
          && !areTypesRelationalComparable(leftType, rightType)) {
        holder.registerProblem(
            binaryExpr,
            "Cannot compare '" + leftType.name() + "' with '" + rightType.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    } else if (operator == CompactTokenTypes.PLUS || operator == CompactTokenTypes.MINUS ||
               operator == CompactTokenTypes.STAR || operator == CompactTokenTypes.SLASH ||
               operator == CompactTokenTypes.PERCENT) {
      if (CompactPrimitiveType.BOOLEAN.equals(leftType)) {
        holder.registerProblem(
            children[0],
            "Arithmetic operator not applicable to 'Boolean'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
      if (CompactPrimitiveType.BOOLEAN.equals(rightType)) {
        holder.registerProblem(
            children[1],
            "Arithmetic operator not applicable to 'Boolean'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    }
  }

  /**
   * Evaluates operand types for unary expressions.
   */
  private static void checkUnaryExpr(@NotNull CompactUnaryExprImpl unaryExpr, @NotNull ProblemsHolder holder) {
    ASTNode operatorNode = unaryExpr.getNode().findChildByType(CompactTokenSets.OPERATORS);
    if (operatorNode == null) {
      return;
    }

    IElementType operator = operatorNode.getElementType();
    CompactExpression operand = null;
    for (PsiElement child : unaryExpr.getChildren()) {
      if (child instanceof CompactExpression) {
        operand = (CompactExpression) child;
        break;
      }
    }

    if (operand == null) {
      return;
    }

    CompactType type = operand.getType();
    if (operator == CompactTokenTypes.NOT) {
      if (!CompactPrimitiveType.UNKNOWN.equals(type) && !CompactPrimitiveType.BOOLEAN.equals(type)) {
        holder.registerProblem(
            operand,
            "Boolean expected, got '" + type.name() + "'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    } else if (operator == CompactTokenTypes.MINUS) {
      if (CompactPrimitiveType.BOOLEAN.equals(type)) {
        holder.registerProblem(
            operand,
            "Unary minus not applicable to 'Boolean'",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    }
  }

  private static boolean areTypesEqualityComparable(@NotNull CompactType left, @NotNull CompactType right) {
    if (left.isAssignableTo(right) || right.isAssignableTo(left)) {
      return true;
    }
    return isUnsignedType(left) && isUnsignedType(right);
  }

  private static boolean areTypesRelationalComparable(@NotNull CompactType left, @NotNull CompactType right) {
    return isUnsignedOrNumericLiteral(left) && isUnsignedOrNumericLiteral(right);
  }

  private static boolean isUnsignedType(@NotNull CompactType type) {
    return type instanceof CompactUintType || type.name().startsWith("Uint");
  }

  private static boolean isUnsignedOrNumericLiteral(@NotNull CompactType type) {
    return type instanceof CompactNumericLiteralType || isUnsignedType(type);
  }
}
