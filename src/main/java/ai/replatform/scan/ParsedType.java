package ai.replatform.scan;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.TypeDeclaration;

/** A top-level type and the file it came from. */
record ParsedType(String id, String pkg, TypeDeclaration<?> decl, CompilationUnit cu, String file) {
}
