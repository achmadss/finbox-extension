package dev.achmad.finbox.compiler

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.Modifier

private const val EXTENSION_ANNOTATION = "dev.achmad.finbox.extension.Extension"
private const val EMAIL_EXTENSION = "dev.achmad.finbox.extension.EmailSource"

/** Must match GENERATED_CLASS in FinboxExtensionPlugin, which puts it in the manifest. */
private const val GENERATED_PACKAGE = "dev.achmad.finbox.extension.generated"
private const val GENERATED_CLASS = "GeneratedExtension"

/**
 * Re-exports the single `@Extension` class under a fixed name, turning a typo'd
 * class name from a runtime failure on the phone into a build error.
 */
class ExtensionProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
) : SymbolProcessor {

    private var invoked = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (invoked) return emptyList()
        invoked = true

        val annotated = resolver.getSymbolsWithAnnotation(EXTENSION_ANNOTATION)
            .filterIsInstance<KSClassDeclaration>()
            .toList()

        val decl = when {
            annotated.isEmpty() -> {
                logger.error(
                    "No @Extension class found. Annotate this extension's entry point with " +
                        "@dev.achmad.finbox.extension.Extension.",
                )
                return emptyList()
            }
            annotated.size > 1 -> {
                val names = annotated.joinToString { it.qualifiedName?.asString().orEmpty() }
                logger.error(
                    "Exactly one @Extension class is allowed per extension, found ${annotated.size}: $names.",
                    annotated.first(),
                )
                return emptyList()
            }
            else -> annotated.single()
        }

        val isExtension = decl.getAllSuperTypes()
            .any { it.declaration.qualifiedName?.asString() == EMAIL_EXTENSION }
        if (!isExtension) {
            logger.error("@Extension class must implement EmailSource.", decl)
            return emptyList()
        }
        if (decl.classKind != ClassKind.CLASS && decl.classKind != ClassKind.OBJECT) {
            logger.error("@Extension must be on a class or object, not a ${decl.classKind}.", decl)
            return emptyList()
        }
        if (Modifier.ABSTRACT in decl.modifiers) {
            logger.error("@Extension class must be concrete; the app instantiates it reflectively.", decl)
            return emptyList()
        }
        if (decl.primaryConstructor?.parameters?.isNotEmpty() == true) {
            logger.error("@Extension class must have a no-argument constructor.", decl)
            return emptyList()
        }

        val fqn = decl.qualifiedName?.asString() ?: run {
            logger.error("@Extension class must be top-level and named.", decl)
            return emptyList()
        }

        val instance = if (decl.classKind == ClassKind.OBJECT) fqn else "$fqn()"

        codeGenerator.createNewFile(
            dependencies = Dependencies(aggregating = false, decl.containingFile!!),
            packageName = GENERATED_PACKAGE,
            fileName = GENERATED_CLASS,
        ).bufferedWriter().use { out ->
            out.write(
                """
                |// Generated from @Extension on $fqn. Do not edit.
                |package $GENERATED_PACKAGE
                |
                |import dev.achmad.finbox.extension.EmailSource
                |
                |class $GENERATED_CLASS : EmailSource by $instance
                |
                """.trimMargin(),
            )
        }

        return emptyList()
    }
}

class ExtensionProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        ExtensionProcessor(environment.codeGenerator, environment.logger)
}
