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
ID : [a-zA-Z_][a-zA-Z0-9_]* ;
STRING : '"' (~('"' | '\\') | '\\' .)* '"' ;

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
        '}'
    ;

varDecl
    : typeNode=type name=ID ';'
    ;

param
    : typeNode=type name=ID
;

type
    : INT LBRACKET brackets+=LBRACKET+  #IntArrayType
    | BOOLEAN                           #BoolType
    | INT                               #IntType
    | VOID                              #VoidType
    | name=ID                           #ClassType
    ;

LBRACKET : '[' ']' ;

methodDecl
    : PUBLIC? (STATIC)?
        returnType=type methodName=ID
        '(' paramList ')'
        '{' varDecl* stmt* '}'
    ;

paramList
    : param (',' param)*
    |
    ;

stmt
    : IF '(' expr ')' stmt (ELSE stmt)?                     #IfStmt
    | WHILE '(' expr ')' stmt                               #WhileStmt
    | var=ID '=' expr ';'                                    #AssignStmt
    | RETURN expr ';'                                        #ReturnStmt
    | RETURN ';'                                             #ReturnVoidStmt
    | expr ';'                                               #ExprStmt
    ;

expr
    : '!' expr                                              #NotExpr
    | methodName=ID '(' (expr (',' expr)*)? ')' #ImplicitMethodCall
    | expr '.' methodName=ID '(' (expr (',' expr)*)? ')' #MethodCall
    | expr '.' LENGTH                                       #LengthExpr
    | NEW name=ID '(' ')'                                  #NewObject
    | NEW name=ID '(' expr (',' expr)* ')'                 #NewObjectWithArgs
    | NEW INT '[' expr ']'                                 #NewArray
    | expr op=('*'|'/') expr                               #BinaryExpr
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
