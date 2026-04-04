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
THIS: 'this';
LENGTH: 'length';
IF     : 'if' ;
ELSE   : 'else' ;
WHILE  : 'while' ;
FOR : 'for' ;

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
    : '{' (stmt)* '}'                                            #CompoundStmt
    | 'if' '(' condition=expr ')' then=stmt 'else' elseStmt=stmt #IfStmt
    | 'while' '(' condition=expr ')' body=stmt                   #WhileStmt
    | var=ID '=' value=expr ';'                                  #AssignStmt
    | arr=expr '[' idx=expr ']' '=' val=expr ';'                 #ArrayAssignStmt
    | expr ';'                                                   #ExprStmt // Permite chamadas de métodos isoladas
    | RETURN (expr)? ';'                                         #ReturnStmt
    |  FOR '(' forInit? ';' expr? ';' forUpdate? ')' body=stmt  #ForStmt
    ;


forInit
    : type name=ID '=' value=expr  // int i = 0
    | name=ID '=' value=expr       //  i = 0
    ;

forUpdate
    : name=ID '=' value=expr       //  i = i + 1
    | expr                         //  i++
    ;

expr
    // Terminais e Parêntesis (Maior Precedência)
    : value=INTEGER                         #IntegerLiteral
    | TRUE                                  #BoolLiteral
    | FALSE                                 #BoolLiteral
    | THIS                                  #ThisLiteral
    | name=ID                               #VarRefExpr
    | '(' inner=expr ')'                    #Parenthesis

    // Instanciação
    | 'new' INT '[' size=expr ']'           #NewIntArray
    | 'new' INT '[' ']' '{' '}'             #NewIntArrayEmpty
    | 'new' INT '[' ']' '{' elements+=expr (',' elements+=expr)* '}'  #NewIntArrayWithInit
    | 'new' name=ID '(' ')'                 #NewObject

    // Acessos e Chamadas
    | obj=expr '[' index=expr ']'          #ArrayAccess
    | obj=expr '.' LENGTH                  #ArrayLength
    | obj=expr '.' name=ID '(' ')' #MethodCallNoArgs
    | obj=expr '.' name=ID '(' singleArg=expr ')' #MethodCallSingleArg
    | obj=expr '.' name=ID '(' first=expr ',' rest+=expr (',' rest+=expr)* ')' #MethodCallMultiArgs
    | obj=expr '.' name=ID                 #FieldAccess

    // Unário
    | op='!' inner=expr                           #NotExpr
    | op='++' inner=expr                          #PreIncrementExpr
    | op='--' inner=expr                          #PreDecrementExpr
    | op='+' inner=expr                           #UnaryPlusExpr
    | op='-' inner=expr                           #UnaryMinusExpr

    // Binários (Ordem de precedência: * / % + - < <= >= > == != && ||)
    | left=expr op=('*' | '/' | '%') right=expr         #BinaryExpr
    | left=expr op=('+' | '-') right=expr               #BinaryExpr
    | left=expr op=('<' | '<=' | '>' | '>=') right=expr #RelationalExpr
    | left=expr op=('==' | '!=') right=expr           #EqualityExpr
    | left=expr op='&&' right=expr                     #LogicalAndExpr
    | left=expr op='||' right=expr                     #LogicalOrExpr
    ;



