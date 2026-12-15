/** A .properties file imported as its text (angular.json: loader): the page's texts, which only the tests read so. */
declare module '*.properties' {
  const text: string;
  export default text;
}
