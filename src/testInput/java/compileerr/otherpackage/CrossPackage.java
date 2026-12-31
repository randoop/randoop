package compileerr.otherpackage;

import compileerr.AmbiguousFields;

/** Does not inherit the package-private field {@code K} of a superclass in another package. */
public class CrossPackage extends AmbiguousFields.PackagePrivateMiddle {}
