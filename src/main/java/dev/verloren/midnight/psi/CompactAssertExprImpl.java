package dev.verloren.midnight.psi;

import com.intellij.lang.ASTNode;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import org.jetbrains.annotations.NotNull;

/**
 * PSI implementation of {@code assert(cond, msg)} expressions, which evaluate to empty tuple {@code Void}.
 */
public class CompactAssertExprImpl extends CompactPsiElement implements CompactExpression {

  private static final CompactPrimitiveType VOID_TYPE = new CompactPrimitiveType("Void");

  /**
   * Constructs an assert expression PSI wrapper.
   */
  public CompactAssertExprImpl(@NotNull ASTNode node) {
    super(node);
  }

  /**
   * Returns {@code Void} (empty tuple {@code []}) per Compact 0.28.0+ semantics.
   */
  @Override
  public @NotNull CompactType getType() {
    return VOID_TYPE;
  }
}
