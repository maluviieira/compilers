grammar Javamm;

@header {
    package pt.up.fe.comp2026;
}

CLASS : 'class' ;
INT : 'int' ;
BOOLEAN : 'boolean' ;
STATIC : 'static' ;
RETURN : 'return' ;
PACKAGE: 'package';
IMPORT: 'import';
PUBLIC: 'public';
PRIVATE: 'private';
PROTECTED: 'protected';
EXTENDS: 'extends';
VOID: 'void' ;
THIS: 'this' ;
NEW: 'new' ;
TRUE: 'true' ;
FALSE: 'false' ;
IF: 'if' ;
ELSE: 'else' ;
WHILE: 'while' ;
LENGTH: 'length' ;

INTEGER : '0' | [1-9][0-9]* ;
STRING : '"' (~('"' | '\\') | '\\' .)* '"' ;
ID : [a-zA-Z_$][a-zA-Z0-9_$]* ;

WS : [ \t\n\r\f]+ -> skip ;

SINGLE_COMMENT: '//' ~[\r\n]*-> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;

program
    : packageDecl importDecl* classNode=classDecl EOF
    ;

importDecl:
    IMPORT importPath+=ID ('.' importPath+=ID)* ';'
;

packageDecl
    : PACKAGE path+=ID ('.' path+=ID)* ';'
    ;

classDecl
    : CLASS name=ID (EXTENDS superClass=ID)?
        '{'
        varDecl*
        methodDecl*
        classBody*
        '}'
    ;

classBody
    : methodDecl
    | varDecl
    ;

varDecl
    : typeNode=type name=ID ';'
    ;

param
    : typeNode=type name=ID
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
        '(' paramList? ')'
        '{' varDecl* stmt* '}'
    ;

methodReturnType
    : type
    | VOID
    ;

paramList
    : param (',' param)*
    |
    ;

stmt
    : '{' stmt* '}'                                             #CompoundStmt
    | IF '(' expr ')' stmt (ELSE stmt)?                     #IfStmt
    | WHILE '(' expr ')' stmt                               #WhileStmt
    | var=ID '=' expr ';'                                    #AssignStmt
    | arr=expr '[' idx=expr ']' '=' val=expr ';'                 #ArrayAssignStmt
    | expr ';'                                               #ExprStmt
    | RETURN expr ';'                                        #ReturnStmt
    | RETURN ';'                                             #ReturnVoidStmt
    ;

expr
    : '!' expr                                              #NotExpr
    | '++' expr                                              #PreIncrementExpr
    | '--' expr                                              #PreDecrementExpr
    | '+' expr                                              #UnaryPlusExpr
    | '-' expr                                              #UnaryMinusExpr

    | NEW name=ID '(' ')'                                  #NewObject
    | NEW name=ID '(' expr (',' expr)* ')'                 #NewObjectWithArgs
    | NEW INT '[' expr ']'                                 #NewArray

    | methodName=ID '(' (expr (',' expr)*)? ')' #ImplicitMethodCall
    | expr '.' methodName=ID '(' (expr (',' expr)*)? ')' #MethodCall

    | expr '.' LENGTH                                       #LengthExpr
    | expr '[' index=expr ']'                              #ArrayAccess

    | expr op=('*'|'/'|'%') expr                               #BinaryExpr
    | expr op=('+'|'-') expr                               #BinaryExpr
    | expr op=('<'|'>'|'<='|'>=') expr                   #BinaryExpr
    | expr op=('&&'|'||') expr                             #BinaryExpr
    | expr op=('=='|'!=') expr                             #BinaryExpr

    | INTEGER                                               #IntegerLiteral
    | STRING                                                #StringLiteral
    | name=ID                                               #VarRefExpr
    | THIS                                                  #ThisExpr
    | TRUE                                                  #BoolLiteral
    | FALSE                                                 #BoolLiteral
    | '(' expr ')'                                          #Parenthesis
    ;
