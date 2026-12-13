package dev.verloren.midnight.inspection;

import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import dev.verloren.midnight.parser.CompactElementTypes;
import dev.verloren.midnight.psi.CompactCallExprImpl;
import dev.verloren.midnight.psi.CompactCastExprImpl;
import dev.verloren.midnight.psi.CompactEnumDefinition;
import dev.verloren.midnight.psi.CompactExpression;
import dev.verloren.midnight.psi.CompactTypeElement;
import dev.verloren.midnight.psi.CompactTypeReferenceImpl;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import dev.verloren.midnight.type.CompactUintType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Validates Compact 0.28.0+/0.29.0+ cast restrictions and hash-function {@code Opaque} input rejections.
 */
final class CompactCastAndCallValidator {

  private static final Set<String> FOREIGN_FIELD_TYPES = Set.of(
      "Secp256k1Base", "Secp256k1Scalar",
      "Secp256r1Base", "Secp256r1Scalar",
      "Curve25519Base", "Curve25519Scalar"
  );

  private static final Set<String> HASH_FUNCTIONS_REJECTING_OPAQUE = Set.of(
      "sha512", "persistentHash", "persistentCommit", "keccak256"
  );

  private CompactCastAndCallValidator() {
  }

  static void checkCastExpr(@NotNull CompactCastExprImpl castExpr, @NotNull ProblemsHolder holder) {
    CompactExpression operand = findFirstExpression(castExpr);
    CompactTypeElement targetElem = findTargetTypeElement(castExpr);
    if (operand == null || targetElem == null) {
      return;
    }

    CompactType sourceType = operand.getType();
    String srcName = sourceType.name();
    boolean isForeignField = FOREIGN_FIELD_TYPES.contains(srcName);
    boolean isNonNativeField = isForeignField || "JubjubScalar".equals(srcName);
    if (!isNonNativeField) {
      return;
    }

    CompactType targetType = targetElem.getType();
    if (isForeignField && isUintTarget(targetType)) {
      holder.registerProblem(
          castExpr,
          "Cannot cast foreign field type '" + srcName + "' to '" + targetType.name() + "'",
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING
      );
      return;
    }

    if (CompactPrimitiveType.BOOLEAN.equals(targetType) || isEnumTarget(targetElem)) {
      holder.registerProblem(
          castExpr,
          "Cannot cast non-native field type '" + srcName + "' to '" + targetType.name() + "'",
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING
      );
    }
  }

  static void checkCallExpr(@NotNull CompactCallExprImpl call, @NotNull ProblemsHolder holder) {
    if (call.isDotCall()) {
      return;
    }
    PsiElement callee = call.getFirstChild();
    if (callee == null || !HASH_FUNCTIONS_REJECTING_OPAQUE.contains(callee.getText())) {
      return;
    }
    ASTNode argsNode = call.getNode().findChildByType(CompactElementTypes.EXPRESSION_SEQUENCE);
    if (argsNode == null) {
      return;
    }
    for (PsiElement child : argsNode.getPsi().getChildren()) {
      if (child instanceof CompactExpression argExpr && argExpr.getType().name().startsWith("Opaque")) {
        holder.registerProblem(
            argExpr,
            "Function '" + callee.getText() + "' does not accept Opaque arguments",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING
        );
      }
    }
  }

  private static @Nullable CompactExpression findFirstExpression(@NotNull CompactCastExprImpl castExpr) {
    for (PsiElement child : castExpr.getChildren()) {
      if (child instanceof CompactExpression expr) {
        return expr;
      }
    }
    return null;
  }

  private static @Nullable CompactTypeElement findTargetTypeElement(@NotNull CompactCastExprImpl castExpr) {
    PsiElement[] children = castExpr.getChildren();
    for (int i = children.length - 1; i >= 0; i--) {
      if (children[i] instanceof CompactTypeElement typeElem) {
        return typeElem;
      }
    }
    return null;
  }

  private static boolean isUintTarget(@NotNull CompactType targetType) {
    return targetType instanceof CompactUintType || targetType.name().startsWith("Uint");
  }

  private static boolean isEnumTarget(@NotNull CompactTypeElement targetElem) {
    return targetElem instanceof CompactTypeReferenceImpl ref
        && ref.resolveTargetDeclaration() instanceof CompactEnumDefinition;
  }
}
