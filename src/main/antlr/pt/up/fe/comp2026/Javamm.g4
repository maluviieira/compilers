grammar Javamm;

@header {
    package pt.up.fe.comp2026;
}

CLASS : 'class' ;
INT : 'int' ;
STATIC : 'static' ;
RETURN : 'return' ;
PACKAGE: 'package';
IMPORT: 'import';
PUBLIC: 'public';
PRIVATE: 'private';
PROTECTED: 'protected';
EXTENDS: 'extends';
BOOLEAN: 'boolean';
TRUE: 'true';
FALSE: 'false';
VOID: 'void';

INTEGER : '0' | [1-9][0-9]* ;
ID : [a-zA-Z_$][a-zA-Z0-9_$]* ;

WS : [ \t\n\r\f]+ -> skip ;

SINGLE_COMMENT: '//' ~[\r\n]*-> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;

//package is mandatory
packageDecl
    : PACKAGE path += ID ('.' path +=ID)* ';'
    ;

program
    : packageDecl importDecl* classNode=classDecl EOF
    ;

importDecl:
    IMPORT name+=ID ('.' name +=ID)* ';'
;

classDecl
    : CLASS name=ID (EXTENDS parentName=ID)?
        '{'
        classBody*
        '}'
    ;

classBody
    : methodDecl
    | varDecl
    ;

varDecl
    : typeNode = type name=ID ';'
    ;

methodParam
    : typeNode = type name=ID
;

type
    : INT '[' ']' #IntArrayType
    | INT #IntType
    | BOOLEAN #BooleanType
    | name=ID '[' ']' #ClassArrayType
    | name=ID #ClassType
    | VOID #VoidType
    ;

methodDecl locals[boolean isStatic=false]
    : visibility=(PUBLIC | PRIVATE | PROTECTED)? (STATIC {$isStatic=true;})?
        returnType=methodReturnType methodName=ID
        '(' parameterList? ')'
        '{' varDecl* stmt* '}'
    ;

methodReturnType
    : type
    | VOID
    ;

parameterList
    : params += methodParam (',' params += methodParam)*
    ;

stmt
    : var = ID '=' expr ';' #AssignStmt //
    | RETURN expr ';' #ReturnStmt
    ;

expr
    : expr op= '*' expr #BinaryExpr //
    | expr op= '+' expr #BinaryExpr //
    | value=INTEGER #IntegerLiteral //
    | value=TRUE #TrueLiteral //
    | value=FALSE #FalseLiteral //
    | name=ID #VarRefExpr //
    ;



