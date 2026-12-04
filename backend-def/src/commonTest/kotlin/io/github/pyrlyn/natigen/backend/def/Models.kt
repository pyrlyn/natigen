package io.github.pyrlyn.natigen.backend.def

import io.github.pyrlyn.natigen.model.ApiModel
import io.github.pyrlyn.natigen.model.EnumConstant
import io.github.pyrlyn.natigen.model.EnumDecl
import io.github.pyrlyn.natigen.model.Header
import io.github.pyrlyn.natigen.model.HeaderRole
import io.github.pyrlyn.natigen.model.IntegerKind
import io.github.pyrlyn.natigen.model.Language
import io.github.pyrlyn.natigen.model.SourceLocation
import io.github.pyrlyn.natigen.model.TypeRef

internal val HERE = SourceLocation("/lib/a.h", 1, 1)

internal fun model(
    headers: List<Header> = listOf(Header("/lib/a.h", "a.h", HeaderRole.INPUT)),
    build: (ApiModel) -> ApiModel = { it },
): ApiModel = build(
    ApiModel(
        target = "arm64-apple-macosx",
        language = Language.C,
        headers = headers,
        compilerOptions = listOf("-I/lib"),
        functions = emptyList(),
        records = emptyList(),
        enums = emptyList(),
        typedefs = emptyList(),
        macros = emptyList(),
        cppDeclarations = emptyList(),
    ),
)

internal fun enumOf(name: String, vararg values: Long): EnumDecl = EnumDecl(
    name = name,
    integerType = TypeRef.Integer(IntegerKind.UNSIGNED_INT),
    fixedType = false,
    constants = values.mapIndexed { index, value -> EnumConstant("${name.uppercase()}_$index", value) },
    location = HERE,
)
