/**
 * File Name: Modality.java
 * Description: The kinds of content a user can ask the application to generate.
 */

package modelrouter.core;

/**
 * The kind of content a request asks for.
 * The user picks it in the user interface; the application never guesses it from the prompt.
 * The modality decides which chain of handlers a request goes through and how it is billed.
 */
public enum Modality {
    /** a written answer, billed by tokens. */
    TEXT,

    /** One or more pictures, billed per picture. */
    IMAGE,

    /** A video clip, billed per second. */
    VIDEO,
}
